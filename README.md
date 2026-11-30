# Miorix
app hỗ trợ cào truyện, lấy raw từ app Manga Up bản nhật

## Clients

- `Miorix/` — Python CLI and local HTTP reader. MangaDex public API plus
  selector-driven HTML sources, DNS-over-HTTPS, proxy rotation, mirrors,
  FlareSolverr, concurrent downloads, CBZ output.
- `MiorixAndroid/` — native Kotlin/Jetpack Compose client. No root needed;
  app-private storage, in-app HTTP/SOCKS proxy, DoH resolver, mirror routing,
  local reader. Both clients use the same source-definition shape.

Point sources at endpoints you control or are authorised to use.
