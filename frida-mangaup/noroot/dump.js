'use strict';
/*
 * dump.js — gom URL trang truyện từ app Manga UP JP.
 *
 * Bám vào OkHttp: mỗi response JSON có chứa "imageUrl" (model Page$MainPage) sẽ được gửi
 * nguyên văn ra host (capture.py). Cũng gửi header của request tới manga-up.com để lấy
 * Authorization nếu ảnh cần token.
 *
 * Không decode protobuf, không đọc file, không sửa state của app.
 */

var SEEN = {};
var LAST_URL = '';
var SCANNED = 0;

function hash(text) {
  var h = 5381;
  for (var i = 0; i < text.length; i++) h = ((h * 33) ^ text.charCodeAt(i)) >>> 0;
  return h.toString(16) + ':' + text.length;
}

function interesting(text) {
  return text.indexOf('ja-img.manga-up.com') !== -1 || text.indexOf('imageUrl') !== -1;
}

function emitBody(text) {
  if (!text || text.length > 4 * 1024 * 1024) return;
  var key = hash(text);
  if (SEEN[key]) return;
  SEEN[key] = true;
  SCANNED++;
  send({ kind: 'body', url: LAST_URL, body: text });
}

function bytesToText(arr) {
  // Frida trả byte[] dưới dạng mảng số hoặc ArrayBuffer, tùy phiên bản.
  var bytes;
  if (arr && typeof arr.length === 'number') bytes = arr;
  else if (typeof ArrayBuffer !== 'undefined' && arr instanceof ArrayBuffer) bytes = new Uint8Array(arr);
  else return '';
  if (bytes.length < 2) return '';
  var first = bytes[0];
  if (first !== 0x7b && first !== 0x5b) return ''; // chỉ JSON: { hoặc [
  var out = '';
  for (var i = 0; i < bytes.length; i += 4096) {
    var chunk = '';
    var end = Math.min(i + 4096, bytes.length);
    for (var j = i; j < end; j++) chunk += String.fromCharCode(bytes[j] & 0xff);
    out += chunk;
  }
  return out;
}

Java.perform(function () {
  var seenUrls = {};

  try {
    var OkHttpClient = Java.use('okhttp3.OkHttpClient');
    var originalNewCall = OkHttpClient.newCall;
    OkHttpClient.newCall.implementation = function (request) {
      try {
        var url = request.url().toString();
        LAST_URL = url;
        if (url.indexOf('manga-up.com') !== -1 && !seenUrls[url]) {
          seenUrls[url] = true;
          send({ kind: 'auth', url: url, headers: request.headers().toString() });
        }
      } catch (e) {}
      return originalNewCall.call(this, request);
    };
  } catch (e) {
    console.log('[!] không hook được OkHttpClient.newCall: ' + e);
  }

  var ResponseBody;
  try {
    ResponseBody = Java.use('okhttp3.ResponseBody');
  } catch (e) {
    console.log('[!] không thấy okhttp3.ResponseBody, app có thể đã đổi network stack: ' + e);
    return;
  }

  // Retrofit + Gson đọc body qua charStream()
  try {
    var originalCharStream = ResponseBody.charStream;
    ResponseBody.charStream.implementation = function () {
      var text = '';
      try {
        text = this.string();
        if (interesting(text)) emitBody(text);
      } catch (e) {}
      return Java.use('java.io.StringReader').$new(text);
    };
  } catch (e) {
    console.log('[!] không hook được charStream: ' + e);
  }

  // Một số đường đọc body dùng string() trực tiếp
  try {
    var originalString = ResponseBody.string;
    ResponseBody.string.implementation = function () {
      var text = originalString.call(this);
      try {
        if (interesting(text)) emitBody(text);
      } catch (e) {}
      return text;
    };
  } catch (e) {
    console.log('[!] không hook được string: ' + e);
  }

  // Dự phòng cho converter đọc bytes()
  try {
    var originalBytes = ResponseBody.bytes;
    ResponseBody.bytes.implementation = function () {
      var data = originalBytes.call(this);
      try {
        var text = bytesToText(data);
        if (text && interesting(text)) emitBody(text);
      } catch (e) {}
      return data;
    };
  } catch (e) {
    console.log('[!] không hook được bytes: ' + e);
  }

  send({ kind: 'ready', message: 'hook đã gắn; mở một chương trong app' });

  // Cho phép host hỏi lại đã bắt được bao nhiêu body
  rpc.exports = {
    stats: function () {
      return { bodies: SCANNED, lastUrl: LAST_URL };
    },
  };
});
