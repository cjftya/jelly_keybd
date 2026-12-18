Shiberu English Word Frequency List 2026
========================================

https://shiberu.app/english-frequency-list

The 80,000 most frequent English words (lemmas, dictionary forms), most
frequent first, counted by Shiberu with its own analyzer.

Files
-----

  en-frequency-2026.tsv         UTF-8, tab-separated, one header row
  en-frequency-2026.tsv.gz      the same file, gzip-compressed
  en-frequency-2026-README.txt  this file
  LICENSE-CC-BY-SA-4.0.txt      Creative Commons Attribution-ShareAlike 4.0 legal code

Stable links to the newest version: https://shiberu.app/data/frequency/en-frequency-latest.tsv
and https://shiberu.app/data/frequency/en-frequency-latest.tsv.gz

Columns
-------

  rank         1 = most frequent
  lemma        the word in its dictionary form
  per_million  blended occurrences per million word tokens

How it was made
---------------

Sources (share of the blend):

  - FineWeb (sample-10BT) (web pages, 15%): ODC-By 1.0; Common Crawl terms of use. https://huggingface.co/datasets/HuggingFaceFW/fineweb
  - HPLT 3.0 (eng_Latn) (web pages, 15%): CC0 1.0 (packaging); the texts belong to their authors. https://hplt-project.org/datasets/v3.0
  - Civil Comments (online comments, 10%): CC0 1.0. https://huggingface.co/datasets/google/civil_comments
  - Stack Exchange (Common Pile v0.1), forums (HPLT 3.0) (online comments, 15%): CC BY-SA 2.5/3.0/4.0; CC0 1.0 (HPLT packaging). https://stackexchange.com/
  - OpenSubtitles v2024 (OPUS) (film and TV subtitles, 25%): OPUS: credit opensubtitles.org and cite Lison & Tiedemann 2016. https://opus.nlpl.eu/OpenSubtitles/corpus/version/OpenSubtitles
  - Creative Commons YouTube (Common Pile v0.1) (transcribed speech and video captions, 10%): CC BY (per video). https://huggingface.co/common-pile
  - English Wikipedia (encyclopedia, 10%): CC BY-SA 4.0. https://en.wikipedia.org/

Every text was run through Shiberu's English analyzer (simplemma with
Shiberu's own corrections, the same tokenizer and lemma rule the Shiberu
Reader uses), so each key is a dictionary form as Shiberu shows it:
went -> go, was -> be, mother's -> mother. Contractions stay whole
(don't, it's, I'm); mid-sentence names keep their capital (Paris).

Each corpus gives a per-million rate for every lemma. The blend is a
weighted median: a lemma's score is the highest rate that corpora holding
at least half of the weight reach, so the informal side (comments, forums,
subtitles, video transcripts) can carry a word, the written side (web +
Wikipedia) needs one informal corpus with it, and no single corpus can
lift its own oddities. A lemma must occur in at least two corpora. In
the web and forum corpora a line repeated across pages is read once and a
word's biggest website counts at most as much as all its other websites
together. A key that differs only in case from a spelling 10 times more
frequent is dropped (Make, AND); months and weekdays stay.
per_million is the blended rate.

Left out: numbers and anything with a digit, non-Latin tokens, single
letters other than a and I, URLs, e-mail addresses and @handles, subtitle
sound notes, speaker labels, credits and lyrics, non-English video
transcripts, machine-translated pages (HPLT labels), essay-mill and
comment-scraper hosts. Names stay; US and UK spellings are separate keys.

Only counts are published: no text from any source is in these files.

Licence
-------

CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/); the legal code is in LICENSE-CC-BY-SA-4.0.txt.
You may copy, share and adapt the list for any purpose, including
commercially, as long as you give credit and share what you adapt from
it (for example a list built from this one) under the same licence.
Please credit it as:

  Shiberu English Word Frequency List 2026 by Shiberu (https://shiberu.app/english-frequency-list), licensed under CC BY-SA 4.0.

Source credits (please keep them with redistributed copies):

  - Contains information from FineWeb (Hugging Face; G. Penedo et al., 2024), made available under the Open Data Commons Attribution License (ODC-By) v1.0, built from Common Crawl.
  - HPLT 3.0 web data (High Performance Language Technologies project; Burchell et al. 2025), packaging released under CC0 1.0, built from the Internet Archive and Common Crawl.
  - Civil Comments (Jigsaw; D. Borkan et al., 2019), news-site comments, CC0 1.0.
  - Posts from 33 everyday Stack Exchange sites (https://stackexchange.com/) by their contributors, CC BY-SA 2.5, 3.0 or 4.0, via Common Pile v0.1 (N. Kandpal et al., 2025, https://huggingface.co/common-pile).
  - HPLT 3.0 pages its web-register labels mark as discussion (see above).
  - OpenSubtitles v2024 from OPUS (http://www.opensubtitles.org/; P. Lison and J. Tiedemann, 2016, "OpenSubtitles2016: Extracting Large Parallel Corpora from Movie and TV Subtitles", LREC 2016).
  - Creative Commons YouTube transcripts from Common Pile v0.1 (N. Kandpal et al., 2025), each video under its uploader's CC BY licence.
  - English Wikipedia (Wikimedia dump 20231101.en), CC BY-SA 4.0.

The sources are credited as their licences and terms ask. The list holds
statistics about the texts (which words occur and how often), not the texts.

Questions and corrections: support@shiberu.app
