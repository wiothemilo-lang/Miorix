# Miorix

app hỗ trợ cào truyện, lấy raw từ app Manga Up bản nhật

## Download

Latest APK: [Miorix v1.0.3](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.3/Miorix-v1.0.3.apk)
 ([release page](https://github.com/wiothemilo-lang/Miorix/releases/tag/v1.0.3)).
 Older: [v1.0.1](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.1/Miorix-v1.0.1.apk),
 [v1.0.0](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.0/Miorix-v1.0.0.apk).

## Clients

- `Miorix/` — Python CLI and local HTTP reader. MangaDex public API plus
  selector-driven HTML sources, DNS-over-HTTPS, proxy rotation, mirrors,
  FlareSolverr, concurrent downloads, CBZ output.
- `MiorixAndroid/` — native Kotlin/Jetpack Compose client. No root needed;
  app-private storage, in-app HTTP/SOCKS proxy, DoH resolver, mirror routing,
  local reader. Both clients use the same source-definition shape.
- `tools/frida-mangaup/` — Frida tooling that captures the page URLs the Manga UP app
  itself receives, then saves the images as WebP plus a CBZ. Two variants:
  [`noroot/`](tools/frida-mangaup/noroot/README.md) embeds `frida-gadget` in a
  re-signed APK, [`root/`](tools/frida-mangaup/root/README.md) runs `frida-server`.
  Start at [`tools/frida-mangaup/README.md`](tools/frida-mangaup/README.md).

Point sources at endpoints you control or are authorised to use.

## What the Frida tool gives you

It hooks OkHttp inside the app and reads the page list the viewer already got, so pages match what
the app shows: a chapter that is open in the app comes out complete (20–60 pages, 1080×1536 WebP),
while a ticket-locked chapter still yields only its 3-page preview. Each chapter lands as
`ch<id>/0001.webp…` plus `ch<id>.cbz`, with `pages.json` recording the source URLs.

Image URLs are signed and expire in about a day, so the tool downloads during the same session.
Both variants ship their own guide with the risks that apply to them — signature change and app data
loss for the gadget build, Play Integrity, OTA and bootloop for the rooted build. For personal use;
do not redistribute.
