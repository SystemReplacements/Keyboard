#!/usr/bin/env python3
"""Builds the keyboard's suggestion dictionaries, src/main/assets/dict/<lang>.gz.

Source: FrequencyWords by Hermit Dave, https://github.com/hermitdave/FrequencyWords (content CC BY-SA 4.0),
word counts from OpenSubtitles 2018. Download content/2018/en/en_full.txt and content/2018/pl/pl_full.txt, then:

    python3 -I tools/make_dicts.py <folder with en_full.txt and pl_full.txt>

Each dictionary is a gzip'd UTF-8 text file, one word per line, sorted by key (byte order):
    <class><key>            when the word is its key
    <class><key>\t<word>    otherwise
key:   the word in lower case without Polish marks or apostrophes (a-z only), so "dziekuje" finds "dziękuję"
       and "dont" finds "don't".
class: how common the word is, one character from '!' up (round(ln(count) * 4.5) + 33).
"""
import gzip
import math
import os
import re
import sys

FOLD = str.maketrans("ąćęłńóśźżéèêëáàâäíìîïóòôöúùûüçñ", "acelnoszzeeeeaaaaiiiioooouuuucn")

# Kept out of the suggestions (they can still be typed, and are learned if used).
BLOCK_PARTS = {
    "en": ["fuck", "shit", "cunt", "bitch", "nigger", "nigga", "faggot", "whore", "slut", "motherf", "asshole",
           "dickhead", "retard", "wank", "twat", "bollock", "pussy"],
    "pl": ["kurw", "chuj", "pierdol", "pierdal", "jeb", "pizd", "skurw", "cwel", "dziwk", "huj", "cipa", "cipy",
           "cipę", "cipie", "kutas", "fiut", "ciota", "pedzi", "zajeb", "dupek", "debil"],
}

# Blocked only as whole words (as parts they're in "cocktail", "dictionary"…).
BLOCK_WORDS = {"cock", "cocks", "dick", "dicks", "tits", "arse", "arsehole", "piss", "pissed", "dupa", "dupy", "dupę"}

# The subtitle counts split contractions ("don" + "'t"): the whole words go back in, the pieces go out.
EN_CONTRACTIONS = {
    "I'm": 4_000_000, "don't": 3_500_000, "it's": 3_500_000, "that's": 2_000_000, "you're": 1_500_000,
    "can't": 1_500_000, "I'll": 1_200_000, "didn't": 1_000_000, "what's": 1_000_000, "let's": 900_000,
    "he's": 900_000, "there's": 700_000, "I've": 700_000, "we're": 700_000, "won't": 500_000, "isn't": 500_000,
    "doesn't": 500_000, "she's": 500_000, "they're": 500_000, "wasn't": 400_000, "you've": 300_000,
    "we'll": 300_000, "I'd": 400_000, "you'll": 300_000, "haven't": 300_000, "aren't": 250_000, "couldn't": 250_000,
    "wouldn't": 250_000, "where's": 200_000, "who's": 150_000, "you'd": 150_000, "shouldn't": 100_000,
    "here's": 150_000, "we've": 150_000, "they'll": 100_000, "he'll": 100_000, "weren't": 80_000,
    "hasn't": 80_000, "they've": 60_000, "how's": 60_000, "she'll": 50_000, "it'll": 60_000, "we'd": 50_000,
    "they'd": 40_000, "he'd": 50_000, "she'd": 30_000, "o'clock": 60_000, "ma'am": 80_000, "y'all": 20_000,
    "ain't": 80_000, "mustn't": 10_000, "needn't": 5_000, "that'll": 20_000, "there'll": 10_000, "who'd": 10_000,
    "what'd": 10_000, "why's": 5_000, "when's": 5_000, "could've": 15_000, "would've": 20_000, "should've": 20_000,
    "might've": 5_000,
}
EN_PIECES = {"don", "didn", "doesn", "isn", "wasn", "weren", "aren", "couldn", "wouldn", "shouldn", "hasn",
             "mustn", "needn", "ain", "ll", "ve", "re", "im", "ive", "youre", "dont", "didnt", "doesnt", "isnt",
             "cant", "wont", "thats", "whats", "theyre", "youve", "youll", "lets"}

LANGS = {
    # language: (letters allowed, how many words at most, fewest uses a word needs)
    "en": (re.compile(r"^[a-z]+$"), 120_000, 20),
    "pl": (re.compile(r"^[a-ząćęłńóśźż]+$"), 300_000, 10),
}


def key_of(word):
    return word.lower().translate(FOLD).replace("'", "")


def build(src, lang, out):
    ok, limit, least = LANGS[lang]
    block = BLOCK_PARTS[lang]
    words = {}
    with open(os.path.join(src, f"{lang}_full.txt"), encoding="utf-8") as f:
        for line in f:
            w, _, c = line.rstrip("\n").rpartition(" ")
            if not c.isdigit():
                continue
            n = int(c)
            if n < least or len(words) >= limit:
                break
            if len(w) < 2 or not ok.match(w) or w in BLOCK_WORDS or any(b in w for b in block):
                continue
            if lang == "en" and w in EN_PIECES:
                continue
            words.setdefault(w, n)
    if lang == "en":
        words.update(EN_CONTRACTIONS)
    if lang == "pl":
        # Subtitles often leave out the marks: "dziekuje" goes when "dziękuję" is at least 4 times as common.
        best = {}
        for w, n in words.items():
            if w != key_of(w):
                best[key_of(w)] = max(best.get(key_of(w), 0), n)
        words = {w: n for w, n in words.items() if w != key_of(w) or best.get(w, 0) < 4 * n}
    # A spelling 50 times rarer than another of the same key is a typo ("możę" next to "może").
    top = {}
    for w, n in words.items():
        top[key_of(w)] = max(top.get(key_of(w), 0), n)
    words = {w: n for w, n in words.items() if 50 * n >= top[key_of(w)]}
    rows = []
    for w, n in words.items():
        k = key_of(w)
        if not re.match(r"^[a-z]+$", k):
            continue
        cls = chr(min(126, round(math.log(n) * 4.5) + 33))
        rows.append((k.encode(), cls + k + ("" if w == k else "\t" + w)))
    rows.sort()
    data = ("\n".join(r for _, r in rows) + "\n").encode("utf-8")
    with gzip.GzipFile(out, "wb", compresslevel=9, mtime=0) as g:
        g.write(data)
    print(f"{lang}: {len(rows)} words, {len(data) // 1024} KB, {os.path.getsize(out) // 1024} KB packed")


if __name__ == "__main__":
    src = sys.argv[1]
    dst = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "assets", "dict")
    os.makedirs(dst, exist_ok=True)
    for lang in LANGS:
        build(src, lang, os.path.join(dst, f"{lang}.gz"))
