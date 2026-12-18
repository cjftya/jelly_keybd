import pathlib, sqlite3, unittest, tempfile, gzip, shutil
from build_dictionary import key
PACK = pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/assets/suggestions/dictionary-v1.db.gz'
class TestDictionary(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        global DB
        DB = pathlib.Path(cls.temp.name) / 'dictionary.db'
        with gzip.open(PACK, 'rb') as source, DB.open('wb') as target:
            shutil.copyfileobj(source, target)
    @classmethod
    def tearDownClass(cls): cls.temp.cleanup()
    def test_integrity(self):
        with sqlite3.connect(DB) as db:
            self.assertEqual(db.execute('PRAGMA integrity_check').fetchone()[0], 'ok')
            for lang in ('ko','en'):
                self.assertGreater(db.execute('SELECT count(*) FROM words WHERE language=?',(lang,)).fetchone()[0], 60000)
    def test_modern_words(self):
        with sqlite3.connect(DB) as db:
            for lang, words in [('ko','안드로이드 갤럭시 코딩 퇴근 챗봇 프롬프트'),('en','chatgpt github kotlin javascript tiktok')]:
                for word in words.split():
                    self.assertIsNotNone(db.execute('SELECT word FROM words WHERE language=? AND search_key=?',(lang,key(word,lang))).fetchone(),word)
    def test_prefix_plan(self):
        with sqlite3.connect(DB) as db:
            sql = 'SELECT word FROM words WHERE language=? AND search_key>=? AND search_key<? ORDER BY score DESC, word LIMIT 12'
            for lang, word in [('ko','안드'),('en','git')]:
                k = key(word,lang); hi = k[:-1]+chr(ord(k[-1])+1)
                args=(lang,k,hi)
                self.assertTrue(any('SEARCH words USING PRIMARY KEY' in row[-1] for row in db.execute('EXPLAIN QUERY PLAN '+sql,args)))
                self.assertTrue(db.execute(sql,args).fetchall())
if __name__=='__main__': unittest.main()
