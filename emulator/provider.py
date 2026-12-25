#!/usr/bin/env python3
"""A stand-in Xtream provider for the emulator: made-up channels, movies and series, a guide, posters
drawn here, and test pictures as streams. Run as: provider.py <folder with live.ts and movie.mp4>"""
import http.server, json, os, re, socketserver, sys, threading, time, urllib.parse
from PIL import Image, ImageDraw, ImageFont

CAP = sys.argv[1]
PORT = 9100
HOST = f"http://10.0.2.2:{PORT}"
LIVE_SECONDS = 120
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
WORDS = ["Glass Orchard", "Neon Tide", "Low Orbit", "Paper Harbour", "Salt Road", "Night Ferry", "Copper Sky",
         "The Lighthouse", "Quiet Engine", "Winter Relay", "Amber Coast", "Second Signal", "Hollow Hill", "Blue Meridian"]
NOW = int(time.time())

CHANNELS = [dict(id=str(9100 + i), num=100 + i, name=f"{['Arena Sports', 'Northline News', 'Kids Corner', 'Pulse Music'][i % 4]} {i // 4 + 1}",
                 cat=str(4 + i % 4), epg=f"ch{i}.example") for i in range(1, 25)]
MOVIES = [dict(id=str(7000 + i), name=WORDS[i % len(WORDS)] + ("" if i < len(WORDS) else f" {i // len(WORDS) + 1}"), cat=str(30 + i % 3)) for i in range(48)]
SERIES = [dict(id=str(8000 + i), name=f"{WORDS[(i * 5) % len(WORDS)]} Station", cat=str(50 + i % 2)) for i in range(18)]


def say(*what):
    print(f"{time.time() - NOW:7.1f}", *what, flush=True)


def poster(n, wide):
    size = (1280, 720) if wide else (400, 600)
    image = Image.new("RGB", size)
    draw = ImageDraw.Draw(image)
    a, b = ((n * 47) % 200 + 30, (n * 91) % 160 + 30, (n * 133) % 200 + 40), ((n * 13) % 80, (n * 31) % 60, (n * 71) % 90)
    for y in range(size[1]):
        t = y / size[1]
        draw.line([(0, y), (size[0], y)], fill=tuple(int(a[k] * (1 - t) + b[k] * t) for k in range(3)))
    draw.ellipse([size[0] * .2, size[1] * .15, size[0] * .8, size[1] * .15 + size[0] * .6], fill=tuple(min(255, c + 50) for c in a))
    draw.text((size[0] * .08, size[1] * .8), f"No. {n}", font=ImageFont.truetype(FONT, size[1] // 12), fill="white")
    path = f"{CAP}/{'wide' if wide else 'poster'}-{n}.jpg"
    image.save(path + ".tmp", "JPEG", quality=85)
    os.replace(path + ".tmp", path)
    return path


def guide():
    out = ['<?xml version="1.0" encoding="UTF-8"?><tv>']
    for c in CHANNELS:
        out.append(f'<channel id="{c["epg"]}"><display-name>{c["name"]}</display-name></channel>')
    first = NOW - NOW % 1800 - 6 * 3600
    for i, c in enumerate(CHANNELS):
        at, k = first, 0
        while at < NOW + 24 * 3600:
            end = at + (1800 if (i + k) % 3 else 3600)
            when = lambda t: time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(t))
            out.append(f'<programme start="{when(at)}" stop="{when(end)}" channel="{c["epg"]}"><title>{WORDS[(i + k) % len(WORDS)]} Live</title><desc>Part {k + 1} of the day on {c["name"]}.</desc></programme>')
            at, k = end, k + 1
    out.append("</tv>")
    return "".join(out)


def answer(action, query):
    if action is None:
        return {"user_info": {"auth": 1, "status": "Active", "exp_date": "1893456000", "max_connections": "3", "active_cons": "0", "allowed_output_formats": ["m3u8", "ts"]},
                "server_info": {"timezone": "UTC"}}
    named = lambda names, first: [{"category_id": str(first + i), "category_name": n} for i, n in enumerate(names)]
    if action == "get_live_categories": return named(["Sports", "News", "Kids", "Music"], 4)
    if action == "get_vod_categories": return named(["Thrillers", "Science Fiction", "Drama"], 30)
    if action == "get_series_categories": return named(["Drama", "Crime"], 50)
    if action == "get_live_streams":
        return [{"num": c["num"], "name": c["name"], "stream_type": "live", "stream_id": c["id"], "stream_icon": "", "epg_channel_id": c["epg"], "category_id": c["cat"],
                 "tv_archive": 0, "tv_archive_duration": 0, "is_adult": 0} for c in CHANNELS]
    if action == "get_vod_streams":
        return [{"name": m["name"], "stream_type": "movie", "stream_id": m["id"], "stream_icon": f"{HOST}/img/poster-{int(m['id']) - 6999}.jpg", "rating": "7.2",
                 "added": str(NOW - 86400 * (i + 1)), "category_id": m["cat"], "container_extension": "mp4", "year": str(2026 - i % 9), "is_adult": "0"} for i, m in enumerate(MOVIES)]
    if action == "get_series":
        return [{"name": s["name"], "series_id": s["id"], "cover": f"{HOST}/img/poster-{int(s['id']) - 7900}.jpg", "backdrop_path": [f"{HOST}/img/wide-{int(s['id']) - 7900}.jpg"],
                 "plot": f"A crew on the edge, in {s['name']}.", "genre": "Drama, Mystery", "releaseDate": "2024-03-01", "rating": "8.1",
                 "last_modified": str(NOW - 86400 * (i + 1)), "category_id": s["cat"], "is_adult": 0} for i, s in enumerate(SERIES)]
    if action == "get_vod_info":
        m = next((m for m in MOVIES if m["id"] == query.get("vod_id")), None)
        if not m: return {"info": [], "movie_data": []}
        n = int(m["id"]) - 6999
        return {"info": {"plot": f"{m['name']}: a night in the harbour, a missing boat, and the one person who saw it leave. By morning the whole town has a story, and none of them agree.",
                         "cast": "Ana Reyes, Tom Hale", "director": "Mia Stone", "genre": "Thriller, Drama", "duration_secs": 7080, "age": "13+", "releasedate": "2026-02-14", "rating": "7.2",
                         "cover_big": f"{HOST}/img/poster-{n}.jpg", "backdrop_path": [f"{HOST}/img/wide-{n}.jpg"],
                         "video": {"codec_name": "hevc", "profile": "Main 10", "width": 3840, "height": 2160, "color_transfer": "smpte2084"},
                         "audio": {"codec_name": "eac3", "channels": 6, "tags": {"language": "eng"}}},
                "movie_data": {"stream_id": m["id"], "container_extension": "mp4"}}
    if action == "get_series_info":
        s = next((s for s in SERIES if s["id"] == query.get("series_id")), None)
        if not s: return {"info": [], "episodes": []}
        return {"info": {"name": s["name"], "plot": f"A crew on the edge, in {s['name']}.", "genre": "Drama, Mystery", "releaseDate": "2024-03-01", "age": "16+", "cast": "Ana Reyes, Tom Hale",
                         "cover": f"{HOST}/img/poster-{int(s['id']) - 7900}.jpg", "backdrop_path": [f"{HOST}/img/wide-{int(s['id']) - 7900}.jpg"]},
                "episodes": {str(n): [{"id": f"{s['id']}{n}{e}", "episode_num": str(e), "season": n, "title": f"{s['name']} - S0{n}E0{e} - Part {e}", "container_extension": "mp4",
                                       "info": {"duration_secs": 2700, "plot": f"Part {e} of season {n}."}} for e in range(1, 7)] for n in (1, 2)}}
    if action == "get_short_epg": return {"epg_listings": []}
    return []


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass

    def send(self, body, kind, code=200):
        body = body if isinstance(body, bytes) else body.encode()
        self.send_response(code)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        url = urllib.parse.urlparse(self.path)
        query = dict(urllib.parse.parse_qsl(url.query))
        path = url.path
        try:
            if path.endswith("/player_api.php"):
                say("api", query.get("action") or "sign-in", query.get("vod_id") or query.get("series_id") or "")
                if (query.get("username"), query.get("password")) != ("viewer", "s3cret"): return self.send('{"user_info":{"auth":0}}', "application/json")
                return self.send(json.dumps(answer(query.get("action"), query)), "application/json")
            if path.endswith("/xmltv.php"):
                say("guide")
                return self.send(guide(), "application/xml")
            picture = re.fullmatch(r"/img/(poster|wide)-(\d+)\.jpg", path)
            if picture:
                name = f"{CAP}/{picture[1]}-{picture[2]}.jpg"
                if not os.path.exists(name): name = poster(int(picture[2]), picture[1] == "wide")
                return self.send(open(name, "rb").read(), "image/jpeg")
            if path.startswith("/live/"): return self.live(path.rsplit("/", 1)[1])
            if path.startswith(("/movie/", "/series/")): return self.file(path)
            say("404", path)
            self.send("no", "text/plain", 404)
        except (BrokenPipeError, ConnectionResetError):
            say("gone", path.rsplit("/", 1)[-1])
            self.close_connection = True

    def live(self, name):
        """A live channel, sent at its own pace, three seconds ahead."""
        say("live", name, self.headers.get("User-Agent"))
        self.close_connection = True
        self.send_response(200)
        self.send_header("Content-Type", "video/mp2t")
        self.send_header("Connection", "close")
        self.end_headers()
        path = f"{CAP}/live.ts"
        size = os.path.getsize(path) // 188 * 188
        rate = size / LIVE_SECONDS
        begin, sent = time.time(), 0
        at = int((begin - NOW) * rate) // 188 * 188
        with open(path, "rb") as f:
            while True:
                due = int((time.time() - begin + 3) * rate)
                n = min(due - sent, 65800) // 188 * 188
                if n <= 0:
                    time.sleep(0.02)
                    continue
                start = (at + sent) % size
                f.seek(start)
                piece = f.read(min(n, size - start))
                self.wfile.write(piece)
                sent += len(piece)

    def file(self, path):
        name, wanted = f"{CAP}/movie.mp4", self.headers.get("Range")
        size = os.path.getsize(name)
        first, last = 0, size - 1
        if wanted:
            match = re.match(r"bytes=(\d+)-(\d*)", wanted)
            first, last = int(match[1]), int(match[2]) if match[2] else size - 1
        say("file", path.rsplit("/", 1)[-1], wanted or "")
        self.send_response(206 if wanted else 200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(last - first + 1))
        if wanted: self.send_header("Content-Range", f"bytes {first}-{last}/{size}")
        self.end_headers()
        with open(name, "rb") as f:
            f.seek(first)
            left = last - first + 1
            while left:
                piece = f.read(min(65536, left))
                self.wfile.write(piece)
                left -= len(piece)

    do_HEAD = do_GET


class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    request_queue_size = 64


if __name__ == "__main__":
    say("ready", len(CHANNELS), "channels")
    Server(("0.0.0.0", PORT), Handler).serve_forever()
