"""Validate the exact asset consumed by the Android runtime, after AAPT packaging."""
import gzip
import pathlib
import sqlite3
import sys
import tempfile
import zipfile

from build_dictionary import key

for apk in sys.argv[1:]:
    with zipfile.ZipFile(apk) as archive, tempfile.TemporaryDirectory() as tmp:
        data = gzip.decompress(archive.read("assets/suggestions/dictionary-v1.pack"))
        db_path = pathlib.Path(tmp) / "dictionary.db"
        db_path.write_bytes(data)
        with sqlite3.connect(db_path) as db:
            assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
            for lang, prefix in (("ko", "안드"), ("en", "git"), ("ko", "ㄱ"), ("en", "h")):
                lo = key(prefix, lang)
                hi = lo[:-1] + chr(ord(lo[-1]) + 1)
                rows = db.execute(
                    "SELECT word FROM words WHERE language=? AND search_key>=? AND search_key<? ORDER BY score DESC, word LIMIT 12",
                    (lang, lo, hi),
                ).fetchall()
                assert rows, (apk, lang, prefix)
            print(f"{apk}: packed dictionary and Korean/English prefix lookup OK")
