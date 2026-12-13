import json
import os
import sys


def _activate_override(override_zip):
    if override_zip and os.path.isfile(override_zip):
        if override_zip not in sys.path:
            sys.path.insert(0, override_zip)
            for mod in list(sys.modules.keys()):
                if mod == "yt_dlp" or mod.startswith("yt_dlp."):
                    del sys.modules[mod]


def _base_opts(ffmpeg_path=None, qjs_path=None):
    opts = {
        "quiet": True,
        "no_warnings": True,
        "nocheckcertificate": False,
        "noplaylist": True,
    }
    if ffmpeg_path and os.path.isfile(ffmpeg_path):
        opts["ffmpeg_location"] = ffmpeg_path
    if qjs_path and os.path.isfile(qjs_path):
        opts["js_runtimes"] = {"quickjs": {"path": qjs_path}}
    return opts


def get_version(override_zip=None):
    _activate_override(override_zip)
    import yt_dlp
    return yt_dlp.version.__version__


def get_info(url, override_zip=None, qjs_path=None):
    _activate_override(override_zip)
    import yt_dlp

    opts = _base_opts(qjs_path=qjs_path)
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=False)
        payload = {
            "title": info.get("title") or "Untitled video",
            "uploader": info.get("uploader") or info.get("channel") or "",
            "durationSec": int(info.get("duration") or 0),
            "thumbnail": info.get("thumbnail") or "",
            "webpageUrl": info.get("webpage_url") or url,
        }
        return json.dumps(payload)


def _format_selector(preset):
    mapping = {
        "BEST_MP4": "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b",
        "P1080": "bv*[height<=1080][ext=mp4]+ba[ext=m4a]/bv*[height<=1080]+ba/b[height<=1080]/b",
        "P720": "bv*[height<=720][ext=mp4]+ba[ext=m4a]/bv*[height<=720]+ba/b[height<=720]/b",
        "P480": "bv*[height<=480][ext=mp4]+ba[ext=m4a]/bv*[height<=480]+ba/b[height<=480]/b",
        "P360": "bv*[height<=360][ext=mp4]+ba[ext=m4a]/bv*[height<=360]+ba/b[height<=360]/b",
        "MP3": "ba/b",
        "M4A": "ba[ext=m4a]/ba/b",
    }
    return mapping.get(preset, mapping["BEST_MP4"])


def download(
    url,
    out_dir,
    preset,
    trim_start=None,
    trim_end=None,
    ffmpeg_path=None,
    qjs_path=None,
    override_zip=None,
    progress_cb=None,
):
    _activate_override(override_zip)
    import yt_dlp

    os.makedirs(out_dir, exist_ok=True)
    final_path = {"value": None}

    def hook(d):
        status = d.get("status")
        if status == "downloading" and progress_cb is not None:
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            downloaded = d.get("downloaded_bytes") or 0
            frac = float(downloaded) / float(total) if total > 0 else -1.0
            eta = int(d.get("eta") or -1)
            progress_cb.onProgress(frac, eta)
        elif status == "finished":
            final_path["value"] = d.get("filename")

    opts = _base_opts(ffmpeg_path=ffmpeg_path, qjs_path=qjs_path)
    opts["format"] = _format_selector(preset)
    opts["outtmpl"] = os.path.join(out_dir, "%(title).80s [%(id)s].%(ext)s")
    opts["progress_hooks"] = [hook]
    opts["restrictfilenames"] = True

    if preset in ("BEST_MP4", "P1080", "P720", "P480", "P360"):
        opts["merge_output_format"] = "mp4"
    elif preset == "MP3":
        opts["postprocessors"] = [
            {
                "key": "FFmpegExtractAudio",
                "preferredcodec": "mp3",
                "preferredquality": "192",
            }
        ]
    elif preset == "M4A":
        opts["postprocessors"] = [
            {
                "key": "FFmpegExtractAudio",
                "preferredcodec": "m4a",
                "preferredquality": "192",
            }
        ]

    if trim_start is not None or trim_end is not None:
        start_val = float(trim_start) if trim_start is not None else 0.0
        end_val = float(trim_end) if trim_end is not None else float("inf")
        opts["download_ranges"] = yt_dlp.utils.download_range_func(None, [(start_val, end_val)])
        opts["force_keyframes_at_cuts"] = False

    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=True)
        requested = info.get("requested_downloads")
        if requested and isinstance(requested, list):
            fp = requested[0].get("filepath")
            if fp and os.path.isfile(fp):
                return fp
        if final_path["value"] and os.path.isfile(final_path["value"]):
            return final_path["value"]
        files = sorted(
            (os.path.join(out_dir, f) for f in os.listdir(out_dir)),
            key=os.path.getmtime,
            reverse=True,
        )
        if not files:
            raise RuntimeError("No output file produced by yt-dlp.")
        return files[0]
