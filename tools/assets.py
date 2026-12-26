"""Refresh the pinned upstream assets. No downloads are needed to type or to run tests."""
import gzip
import hashlib
import io
import math
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
from urllib.request import urlopen
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1] / "app/src/main/assets"
MODEL = ("https://huggingface.co/wasi-master/wmkeyboard-context-models/"
         "resolve/c7e776defa148faa3204accb039f6a6bb9c34f4a/")
WORDS = "https://downloads.sourceforge.net/project/wordlist/speller/2026.02.25/wordlist-en_US-2026.02.25.zip"

# Word sizes, from common (10) to obscure. The list above has no such grading.
SIZES = "https://downloads.sourceforge.net/project/wordlist/SCOWL/2020.12.07/scowl-2020.12.07.tar.gz"
SIZES_DIGEST = "5587667caa20c4891390c2d42dbb4d5c4c3f41bee77af1457ece3ba23fb859cc"
# How often words turn up in recent text, including names, brands and slang that no dictionary has.
COUNTS = ("https://files.pythonhosted.org/packages/24/61/62835c475d69872d30689f284497853fe33fe1d6dd18f57346d13305861d/"
          "wordfreq-3.1.1-py3-none-any.whl")
COUNTS_DIGEST = "4b1c6ecffc6198be3396d5cf871c4423ca71c907c231348d352dd54d62b97473"
# Grades, matching TapSuggestions.java. Counts are in centibels: 600 is one word in a million, 700 one in ten million.
USUAL, UNCOMMON, OBSCURE = 60, 65, 70
CREDITS = """The word list (english.txt) is adapted from wordfreq 3.1.1 by Robyn Speer
(https://github.com/rspeer/wordfreq) and SCOWL. It keeps wordfreq's more common English words, minus likely
typos, grouped by how common they are. The adapted list is available under the Creative Commons
Attribution-ShareAlike 4.0 license: https://creativecommons.org/licenses/by-sa/4.0/

wordfreq draws on Google Books Ngrams (https://books.google.com/ngrams), the Leeds Internet Corpus, Wikipedia,
ParaCrawl (https://paracrawl.eu), OPUS OpenSubtitles 2018 (http://www.opensubtitles.org/), Twitter and the
SUBTLEX word lists by Marc Brysbaert et al., which are freely available
(http://crr.ugent.be/programs-data/subtitle-frequencies).

Robyn Speer. (2022). rspeer/wordfreq: v3.0 (v3.0.2). Zenodo. https://doi.org/10.5281/zenodo.7199437

wordfreq's own license:

"""


def fetch(url, digest):
    with urlopen(url, timeout=90) as response:
        data = response.read()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(f"Check the SHA-256 for {url}")
    return data


def unpack(data):
    """Read the few MessagePack types the counts use, without a dependency."""
    at = 0

    def take(n):
        nonlocal at
        at += n
        return data[at - n:at]

    def number(n):
        return int.from_bytes(take(n), "big")

    def value():
        tag = number(1)
        if tag < 0x80:
            return tag
        if tag < 0x90:
            return {value(): value() for _ in range(tag & 15)}
        if tag < 0xa0:
            return [value() for _ in range(tag & 15)]
        if tag < 0xc0:
            return take(tag & 31).decode()
        if tag in (0xcc, 0xcd, 0xce):
            return number(1 << tag - 0xcc)
        if tag in (0xd9, 0xda):
            return take(number(1 << tag - 0xd9)).decode()
        if tag in (0xdc, 0xdd):
            return [value() for _ in range(number(2 << tag - 0xdc))]
        raise ValueError(f"Unexpected MessagePack tag {tag:#x}")
    return value()


def counts(archive):
    with ZipFile(io.BytesIO(archive)) as bundle:
        header, *levels = unpack(gzip.decompress(bundle.read("wordfreq/data/large_en.msgpack.gz")))
        notice = bundle.read("wordfreq-3.1.1.dist-info/LICENSE.txt").decode()
    if header != {"format": "cB", "version": 1}:
        raise ValueError(f"Unexpected word counts: {header}")
    return {word: rarity for rarity, words in enumerate(levels) for word in words}, notice


def tiers(words, archive, extra):
    """Group the dictionary by how common each word is, and add longer obscure words as the last group."""
    size, everywhere = {}, set()
    with tarfile.open(fileobj=io.BytesIO(archive)) as bundle:
        for item in bundle:
            name = re.search(r"/final/(english|american|british|british_z|canadian|australian)-words\.(\d+)$", item.name)
            if name:
                for word in bundle.extractfile(item).read().decode("latin-1").split():
                    everywhere.add(word)
                    if name[1] in ("english", "american") and int(name[2]) <= OBSCURE:
                        size[word] = min(int(name[2]), size.get(word, 99))
            elif item.name.endswith("/Copyright"):
                notice = bundle.extractfile(item).read().decode("latin-1")
    groups = {20: set(), 35: set(), 50: set(extra), USUAL: set(), UNCOMMON: set(), OBSCURE: set()}
    for word in words - groups[50]:
        # The newer list also has words that this grading predates.
        groups[next(g for g in groups if min(size.get(word, USUAL), USUAL) <= g)].add(word)
    # A short obscure word is almost always a typo for a common one.
    groups[OBSCURE] = {w for w in size if re.fullmatch("[a-z]{5,24}", w)} - words - groups[50]
    return groups, everywhere, notice


def slips(word):
    """Everything one letter away with the same first letter."""
    letters = "abcdefghijklmnopqrstuvwxyz"
    for i in range(1, len(word) + 1):
        yield from (word[:i] + c + word[i:] for c in letters)
        if i < len(word):
            yield word[:i] + word[i + 1:]
            yield from (word[:i] + c + word[i + 1:] for c in letters)
            yield word[:i] + word[i + 1:i + 2] + word[i] + word[i + 2:]


def american(word):
    return (word.replace("is", "iz"), word.replace("ys", "yz"), word.replace("our", "or"), word.replace("ll", "l"),
            word.replace("ae", "e"), word.replace("oe", "e"), re.sub("re([sd]?)$", r"er\1", word),
            word.replace("ogue", "og"), word.replace("ence", "ense"))


def add_used(groups, everywhere, count):
    """Add words that people use often enough that they aren't slips or misspellings of something else."""
    have = set().union(*(groups[g] for g in groups if g <= USUAL))
    rare = 999
    listed = {w for w in everywhere - have if re.fullmatch("[a-z]{2,24}", w) and count.get(w, rare) <= 760}
    other = {w for w in count.keys() - have - everywhere
             if re.fullmatch("[a-z]{3,24}", w) and count[w] <= (600 if len(w) == 3 else 720)}
    # A typist's slip of "don't" is as likely as one of a dictionary word.
    known = [w for w in have if count.get(w, rare) <= 640]
    known += [w for w in count if re.fullmatch("[a-z]+'(t|s|m|d|re|ve|ll)", w) and count[w] <= 600]
    nats = {w: count[w] * math.log(10) / 100 for w in [*known, *listed, *other]}
    lines = [f"base {w} {nats[w]:.2f}" for w in known] + [f"new {w} {nats[w]:.2f}" for w in sorted(listed | other)]
    with tempfile.TemporaryDirectory() as out:
        root = Path(__file__).resolve().parents[1]
        core = root / "app/src/main/java/dev/steady/keys/core"
        subprocess.run(["javac", "-nowarn", "-d", out, *map(str, core.glob("*.java")), str(root / "tools/GradeWords.java")], check=True)
        kept = set(subprocess.run(["java", "-cp", out, "dev.steady.keys.core.GradeWords", str(ROOT / "en_context.wmlm")], input="\n".join(lines),
                                  text=True, stdout=subprocess.PIPE, check=True).stdout.split())
    kept.discard("alot")
    # "Definately" is no slip of the finger, but it isn't a word either.
    kept -= {w for w in other & kept if len(w) >= 6 and any(count.get(x, rare) <= count[w] - 150 for x in slips(w) if x != w and x in have)}
    for word in kept:
        if count[word] <= 600 and not have.intersection(set(american(word)) - {word}):
            grade = USUAL
        else:
            grade = UNCOMMON if count[word] <= 720 else OBSCURE
        groups[grade].add(word)
    groups[OBSCURE] -= groups[USUAL] | groups[UNCOMMON]


def write(groups):
    (ROOT / "english.txt").write_text("".join(f"#{g}\n" + "\n".join(sorted(w)) + "\n" for g, w in groups.items()))


if __name__ == "__main__":
    ROOT.mkdir(parents=True, exist_ok=True)
    model = fetch(MODEL + "en_context.wmlm", "fef5aae9cbf11bd290ea5dd2817cc65d098072f4585f073f9c557d2ce674f040")
    license_text = fetch(MODEL + "LICENSE", "546660fbf66e930b4eef9528309460d971640825b6af2cae84b8afd105be398b")
    (ROOT / "en_context.wmlm").write_bytes(model)
    archive = fetch(WORDS, "caeb6ee8a38e98ccbd6e5c717889a1bab68073dcba8a9c0ca6570641926913e9")
    with ZipFile(io.BytesIO(archive)) as bundle:
        # Skip capitalized names, abbreviations and mechanical possessives.
        words = {w for w in bundle.read("en_US.txt").decode().splitlines() if re.fullmatch("[a-z]{2,24}", w)}
        readme = bundle.read("README_en_US.txt").decode().replace("\r\n", "\n")
    extra = (Path(__file__).parent / "extra-words.txt").read_text().split()
    groups, everywhere, notice = tiers(words, fetch(SIZES, SIZES_DIGEST), extra)
    count, count_notice = counts(fetch(COUNTS, COUNTS_DIGEST))
    add_used(groups, everywhere, count)
    write(groups)
    (ROOT / "SCOWL-LICENSE.txt").write_text(readme + "\n\nSCOWL 2020.12.07, used to grade words by size:\n\n" + notice)
    (ROOT / "WORDFREQ-LICENSE.txt").write_text(CREDITS + count_notice)
    (ROOT / "WM-LICENSE.txt").write_bytes(license_text)
    print(f"{sum(map(len, groups.values())):,} dictionary entries before merging the model vocabulary")
