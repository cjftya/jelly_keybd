#!/usr/bin/env python3
"""Build the bundled indexed dictionary from pinned Shiberu files and legacy TSVs."""
import argparse, csv, gzip, hashlib, math, pathlib, re, sqlite3, unicodedata, shutil

ROOT = pathlib.Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets/suggestions'
HASHES = {'ko': '6d219d79a027b8a4ca066b3e11fba84c49f9f93dfe7cad0e27d88fd9a8af4a3e',
          'en': 'fc330dd4d6249e4789e215c624f0391ea14a3669c153731b68fd4e96064cf6b8'}
INITIALS = 'ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ'
VOWELS = 'ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ'
FINALS = ' ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ'
def key(word, lang):
    if lang == 'en': return word.lower()
    parts = []
    for c in word:
        if '가' <= c <= '힣':
            i = ord(c) - ord('가')
            parts.append(INITIALS[i // 588] + VOWELS[i % 588 // 28] + FINALS[i % 28].strip())
        else: parts.append(c)
    return ''.join(parts)

def valid(word, lang):
    return 0 < len(word) < 32 and bool(re.fullmatch(r"[가-힣ㄱ-ㅣ]+" if lang == 'ko' else r"[A-Za-z]+(?:'[A-Za-z]+)*", word))

def build(data):
    db_path = ASSETS / 'dictionary-v1.db'
    db_path.unlink(missing_ok=True)
    db = sqlite3.connect(db_path)
    db.execute('PRAGMA user_version=1')
    db.execute('CREATE TABLE words (language TEXT NOT NULL, search_key TEXT NOT NULL, word TEXT NOT NULL, score INTEGER NOT NULL, PRIMARY KEY(language, search_key)) WITHOUT ROWID')
    for lang in ('ko', 'en'):
        src = data / (lang + '.tsv.gz')
        assert hashlib.sha256(src.read_bytes()).hexdigest() == HASHES[lang], f'Unexpected {lang} dataset checksum'
        entries = {}
        def put(word, score):
            word = unicodedata.normalize('NFC', word)
            if not valid(word, lang): return
            k = key(word, lang)
            if k not in entries or score > entries[k][1]: entries[k] = (word, score)
        with gzip.open(src, 'rt', encoding='utf-8', newline='') as stream:
            for row in csv.DictReader(stream, delimiter='\t'):
                # Log-scaled corpus frequency, comparable across languages.
                score = round(1000 * math.log1p(float(row['per_million']) * 100))
                put(row['lemma'], score)
        legacy = [line.split('\t') for line in (ASSETS / f'{lang}-words.txt').read_text().splitlines()]
        total = sum(int(count) for _, count in legacy)
        for word, count in legacy:
            k = key(word, lang)
            if k not in entries:
                # Retain actual inflections; do not let old subtitle frequencies override modern ones.
                put(word, round(700 * math.log1p(int(count) / total * 1e8)))
        db.executemany('INSERT INTO words VALUES (?,?,?,?)', ((lang,k,w,s) for k,(w,s) in sorted(entries.items())))
        print(lang, len(entries))
    db.commit()
    db.execute('VACUUM')
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    print(db_path, db_path.stat().st_size, 'bytes')
    db.close()
    with db_path.open('rb') as source, (ASSETS / 'dictionary-v1.db.gz').open('wb') as target:
        with gzip.GzipFile(fileobj=target, mode='wb', filename='', mtime=0, compresslevel=9) as compressed:
            shutil.copyfileobj(source, compressed)
    db_path.unlink()

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('source_dir', type=pathlib.Path, help='Directory with ko.tsv.gz and en.tsv.gz (pinned SHA-256 above)')
    build(parser.parse_args().source_dir)
