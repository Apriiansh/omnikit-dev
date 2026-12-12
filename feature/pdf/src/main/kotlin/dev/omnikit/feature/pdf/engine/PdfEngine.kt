package dev.omnikit.feature.pdf.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PdfEngine
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val initialized = AtomicBoolean(false)

        private fun ensureInit() {
            if (initialized.compareAndSet(false, true)) {
                PDFBoxResourceLoader.init(context)
            }
        }

        suspend fun getPageCount(uri: Uri): Int =
            withContext(Dispatchers.IO) {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                } ?: 0
            }

        suspend fun renderThumbnail(
            uri: Uri,
            pageIndex: Int,
            targetWidthPx: Int = 240,
        ): Bitmap? =
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (pageIndex !in 0 until renderer.pageCount) return@use null
                            renderer.openPage(pageIndex).use { page ->
                                val scale = targetWidthPx.toFloat() / page.width.coerceAtLeast(1)
                                val height = (page.height * scale).toInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(targetWidthPx, height, Bitmap.Config.ARGB_8888)
                                bitmap.eraseColor(android.graphics.Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmap
                            }
                        }
                    }
                }.getOrNull()
            }

        suspend fun merge(
            uris: List<Uri>,
            onProgress: suspend (Float) -> Unit,
        ): ByteArray =
            withContext(Dispatchers.IO) {
                ensureInit()
                require(uris.size >= 2) { "Select at least two PDF files to merge." }
                val tempFiles = mutableListOf<File>()
                try {
                    val merger = PDFMergerUtility()
                    val out = ByteArrayOutputStream()
                    merger.destinationStream = out
                    uris.forEachIndexed { idx, uri ->
                        val temp = copyToTemp(uri, "merge_$idx.pdf")
                        tempFiles.add(temp)
                        merger.addSource(temp)
                        onProgress((idx + 1).toFloat() / (uris.size + 1))
                    }
                    merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                    onProgress(1f)
                    out.toByteArray()
                } finally {
                    tempFiles.forEach { it.delete() }
                }
            }

        suspend fun split(
            uri: Uri,
            rangeExpression: String,
            eachPageSeparate: Boolean,
            onProgress: suspend (Float) -> Unit,
        ): List<Pair<String, ByteArray>> =
            withContext(Dispatchers.IO) {
                ensureInit()
                val temp = copyToTemp(uri, "split_src.pdf")
                try {
                    PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { source ->
                        val indices = PdfPageRangeParser.parse(rangeExpression, source.numberOfPages)
                        if (eachPageSeparate) {
                            indices.mapIndexed { idx, pageIdx ->
                                val bytes =
                                    PDDocument().use { single ->
                                        single.importPage(source.getPage(pageIdx))
                                        toBytes(single)
                                    }
                                onProgress((idx + 1).toFloat() / indices.size)
                                "page_${pageIdx + 1}.pdf" to bytes
                            }
                        } else {
                            val bytes =
                                PDDocument().use { target ->
                                    indices.forEachIndexed { idx, pageIdx ->
                                        target.importPage(source.getPage(pageIdx))
                                        onProgress((idx + 1).toFloat() / indices.size)
                                    }
                                    toBytes(target)
                                }
                            listOf("extracted.pdf" to bytes)
                        }
                    }
                } finally {
                    temp.delete()
                }
            }

        suspend fun imagesToPdf(
            imageUris: List<Uri>,
            pageSize: PdfPageSize,
            marginPt: Float,
            onProgress: suspend (Float) -> Unit,
        ): ByteArray =
            withContext(Dispatchers.IO) {
                ensureInit()
                require(imageUris.isNotEmpty()) { "Select at least one image." }
                PDDocument().use { doc ->
                    imageUris.forEachIndexed { idx, uri ->
                        val bitmap = decodeImage(uri)
                        try {
                            val rect =
                                if (pageSize == PdfPageSize.FIT_IMAGE) {
                                    PDRectangle(bitmap.width.toFloat(), bitmap.height.toFloat())
                                } else {
                                    PDRectangle(pageSize.widthPt, pageSize.heightPt)
                                }
                            val page = PDPage(rect)
                            doc.addPage(page)
                            val pdImage = JPEGFactory.createFromImage(doc, bitmap, 0.88f)
                            val margin = if (pageSize == PdfPageSize.FIT_IMAGE) 0f else marginPt
                            val availW = (rect.width - margin * 2f).coerceAtLeast(1f)
                            val availH = (rect.height - margin * 2f).coerceAtLeast(1f)
                            val scale = minOf(availW / bitmap.width, availH / bitmap.height)
                            val drawW = bitmap.width * scale
                            val drawH = bitmap.height * scale
                            val x = (rect.width - drawW) / 2f
                            val y = (rect.height - drawH) / 2f

                            PDPageContentStream(doc, page).use { cs ->
                                cs.drawImage(pdImage, x, y, drawW, drawH)
                            }
                        } finally {
                            bitmap.recycle()
                        }
                        onProgress((idx + 1).toFloat() / imageUris.size)
                    }
                    toBytes(doc)
                }
            }

        suspend fun compress(
            uri: Uri,
            preset: PdfCompressPreset,
            onProgress: suspend (Float) -> Unit,
        ): ByteArray =
            withContext(Dispatchers.IO) {
                ensureInit()
                val temp = copyToTemp(uri, "compress_src.pdf")
                try {
                    PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                        val total = doc.numberOfPages.coerceAtLeast(1)
                        for (pageIndex in 0 until doc.numberOfPages) {
                            val page = doc.getPage(pageIndex)
                            val resources = page.resources ?: continue
                            for (name in resources.xObjectNames) {
                                val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                                if (xObj is PDImageXObject) {
                                    val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                                    try {
                                        val scaled = scaleDownIfNeeded(bmp, preset.maxDimPx)
                                        try {
                                            val reencoded = JPEGFactory.createFromImage(doc, scaled, preset.jpegQuality)
                                            resources.put(name, reencoded)
                                        } finally {
                                            if (scaled !== bmp) scaled.recycle()
                                        }
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                            }
                            onProgress((pageIndex + 1).toFloat() / total)
                        }
                        toBytes(doc)
                    }
                } finally {
                    temp.delete()
                }
            }

        suspend fun organizePages(
            uri: Uri,
            edits: List<PageEditSpec>,
            onProgress: suspend (Float) -> Unit,
        ): ByteArray =
            withContext(Dispatchers.IO) {
                ensureInit()
                require(edits.isNotEmpty()) { "Keep at least one page." }
                val temp = copyToTemp(uri, "organize_src.pdf")
                try {
                    PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { source ->
                        PDDocument().use { target ->
                            edits.forEachIndexed { idx, edit ->
                                require(edit.originalIndex in 0 until source.numberOfPages) {
                                    "Page index ${edit.originalIndex} out of bounds."
                                }
                                val imported = target.importPage(source.getPage(edit.originalIndex))
                                val newRotation = (imported.rotation + edit.extraRotation) % 360
                                imported.rotation = if (newRotation < 0) newRotation + 360 else newRotation
                                onProgress((idx + 1).toFloat() / edits.size)
                            }
                            toBytes(target)
                        }
                    }
                } finally {
                    temp.delete()
                }
            }

        private fun scaleDownIfNeeded(
            bitmap: Bitmap,
            maxDim: Int,
        ): Bitmap {
            val largest = maxOf(bitmap.width, bitmap.height)
            if (largest <= maxDim) return bitmap
            val ratio = maxDim.toFloat() / largest
            val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
            val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, w, h, true)
        }

        private fun decodeImage(uri: Uri): Bitmap =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: error("Cannot decode image.")
            }

        private fun copyToTemp(
            uri: Uri,
            name: String,
        ): File {
            val file = File(context.cacheDir, "omni_${System.nanoTime()}_$name")
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot open selected PDF.")
            return file
        }

        private fun toBytes(doc: PDDocument): ByteArray =
            ByteArrayOutputStream().use { out ->
                doc.save(out)
                out.toByteArray()
            }
    }
