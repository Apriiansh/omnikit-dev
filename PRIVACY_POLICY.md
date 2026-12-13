# Slabkit Privacy Policy

**Last updated:** December 13, 2026

Slabkit is an offline-first Android utility app for image conversion, PDF editing, text scanning (OCR), video/audio conversion, and media downloading.

## 1. Local processing

All file processing runs on your device. Slabkit does not upload your images, PDFs, videos, audio files, camera photos, screen captures, or extracted text to our servers. There are no user accounts.

## 2. Permissions

Slabkit requests Android permissions only for the features you use:

- **Camera (`CAMERA`):** Captures a still photo for offline OCR text recognition. Photos are deleted from the temporary cache after scanning.
- **Display over other apps (`SYSTEM_ALERT_WINDOW`) and Screen capture (`MediaProjection`):** Used only when you start the floating screen OCR scanner. Captures a single frame on tap, runs offline OCR, and discards the frame from memory.
- **Notifications (`POST_NOTIFICATIONS`):** Shows progress for active background jobs and the active screen scanner.
- **Internet (`INTERNET`):** Used only when you download media links, update the `yt-dlp` engine, or keep telemetry enabled.

## 3. Optional telemetry

You can turn telemetry on or off during first start and at any time in **Settings → Privacy and telemetry**.

- **Crash reports (Sentry):** Sends technical crash stack traces and device/OS metadata to help fix bugs. Personal data (`sendDefaultPii`) is disabled.
- **Anonymous usage analytics (PostHog):** Counts completed tool runs (for example, `tool = image`). Slabkit never sends file names, file contents, URLs, or personal identifiers.

## 4. Data stored on your device

- Output files are saved to your public folders (`Pictures/Slabkit`, `Movies/Slabkit`, `Music/Slabkit`, `Documents/Slabkit`, or the folder name you set).
- Job history is stored locally in an on-device SQLite database. You can clear or delete entries in the **Activity** tab.

## 5. Contact

If you have questions about this policy, open an issue on the project repository:
https://github.com/Apriiansh/omnikit-dev
