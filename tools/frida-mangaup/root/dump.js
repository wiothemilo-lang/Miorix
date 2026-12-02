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
var DEBUG = false;
var NOTED = 0;
var RECENT = [];   // vài URL request gần nhất, để capture.py tìm chapter id

function hash(text) {
  var h = 5381;
  for (var i = 0; i < text.length; i++) h = ((h * 33) ^ text.charCodeAt(i)) >>> 0;
  return h.toString(16) + ':' + text.length;
}

// Chế độ gỡ lỗi: ghi lại mọi body đọc qua OkHttp, kể cả body không khớp bộ lọc.
function note(where, text) {
  if (!DEBUG) return;
  var s = String(text || '');
  NOTED++;
  var head = s.slice(0, 240).replace(/\s+/g, ' ');
  console.log('[dbg#' + NOTED + ' ' + where + '] len=' + s.length + ' url=' + (LAST_URL || '?') + ' head=' + head);
}

function interesting(text) {
  // Body của app Manga UP là **protobuf** (không phải JSON): ảnh nằm ở field chuỗi dạng
  // https://ja-img.manga-up.com/secure/<ts>/manga/high/<chapter>/<chapter>_001.webp
  // nên chỉ cần quét chuỗi URL trong bytes.
  return text.indexOf('/manga/high/') !== -1;
}

function emitBody(text) {
  if (!text || text.length > 4 * 1024 * 1024) return;
  var key = hash(text);
  if (SEEN[key]) return;
  SEEN[key] = true;
  SCANNED++;
  send({ kind: 'body', url: LAST_URL, body: text, recent: RECENT.slice() });
}

function bytesToText(arr) {
  // Frida trả byte[] dưới dạng mảng số hoặc ArrayBuffer, tùy phiên bản.
  var bytes;
  if (arr && typeof arr.length === 'number') bytes = arr;
  else if (typeof ArrayBuffer !== 'undefined' && arr instanceof ArrayBuffer) bytes = new Uint8Array(arr);
  else return '';
  if (bytes.length < 2) return '';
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
      RECENT.push(url);
      if (RECENT.length > 8) RECENT.shift();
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
        note('charStream', text);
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
        note('string', text);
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
        note('bytes', text);
        if (text && interesting(text)) emitBody(text);
      } catch (e) {}
      return data;
    };
  } catch (e) {
    console.log('[!] không hook được bytes: ' + e);
  }

  // Retrofit/OkHttp ở app này đọc body qua byteStream() (đo bằng probe: byteStream + close).
  // Đọc hết vào bộ nhớ rồi trả lại stream mới để app vẫn đọc được bình thường.
  try {
    var ByteArrayInputStream = Java.use('java.io.ByteArrayInputStream');
    var ByteArrayOutputStream = Java.use('java.io.ByteArrayOutputStream');
    var originalByteStream = ResponseBody.byteStream;
    ResponseBody.byteStream.implementation = function () {
      var stream;
      try {
        stream = originalByteStream.call(this);
      } catch (e) {
        return null;
      }
      var data;
      try {
        var out = ByteArrayOutputStream.$new();
        var buf = Java.array('byte', new Array(16384).fill(0));
        var n;
        var total = 0;
        while ((n = stream.read(buf)) > 0) {
          out.write(buf, 0, n);
          total += n;
          if (total > 8 * 1024 * 1024) break;   // ảnh lớn thì thôi, không cần
        }
        try { stream.close(); } catch (e2) {}
        data = out.toByteArray();
      } catch (e) {
        return stream;
      }
      var text = '';
      try {
        text = bytesToText(data);
      } catch (e) {}
      if (text) {
        note('byteStream', text);
        if (interesting(text)) emitBody(text);
      }
      return ByteArrayInputStream.$new(data);
    };
    console.log('[i] đã hook byteStream');
  } catch (e) {
    console.log('[!] không hook được byteStream: ' + e);
  }

  send({ kind: 'ready', message: 'hook đã gắn; mở một chương trong app' });

  // Cho phép host hỏi lại đã bắt được bao nhiêu body
  rpc.exports = {
    stats: function () {
      return { bodies: SCANNED, noted: NOTED, lastUrl: LAST_URL };
    },
    debug: function (on) {
      DEBUG = !!on;
      console.log('[dbg] chế độ gỡ lỗi: ' + (DEBUG ? 'BẬT' : 'tắt'));
      return DEBUG;
    },
  };
});
