"""Check the words people use against Wiktionary, which has names and slang and labels misspellings.

The source changes weekly and is too large to fetch on every build, so the result is checked in:

    curl -sSfL https://kaikki.org/dictionary/English/kaikki.org-dictionary-English.jsonl.gz | gunzip |
        python3 tools/wiktionary.py > tools/wiktionary-words.txt

Reads Wiktextract's English entries. Writes "+word" for a word with a current, ordinary sense, and "-word"
for one that only has misspelled, obsolete or otherwise unusual senses. Other words are left out.
"-word=other" is a misspelling of another word.
"""
import json
import re
import sys
from assets import COUNTS, COUNTS_DIGEST, RAREST, counts, fetch

UNUSUAL = {"misspelling", "obsolete", "archaic", "no-gloss", "nonstandard", "pronunciation-spelling", "rare", "dialectal", "eye-dialect"}


def ordinary(sense):
    gloss = " ".join(sense.get("glosses", []))[:60].lower()
    categories = " ".join(c if isinstance(c, str) else c.get("name", "") for c in sense.get("categories", []))
    return not UNUSUAL.intersection(sense.get("tags", [])) and "misspelling" not in categories and not any(
        s in gloss for s in ("misspelling of", "misconstruction", "eye dialect", "pronunciation spelling"))


def meant(sense):
    """The word a misspelling stands for."""
    if "misspelling" in sense.get("tags", []) or any("isspelling of" in g for g in sense.get("glosses", [])):
        for form in sense.get("form_of", []) + sense.get("alt_of", []):
            other = form.get("word", "").replace("\u2019", "'")
            if re.fullmatch("[A-Za-z']{2,24}", other):
                return other.lower()


if __name__ == "__main__":
    count, _ = counts(fetch(COUNTS, COUNTS_DIGEST))
    vouched, targets = {}, {}
    for line in sys.stdin.buffer:
        entry = json.loads(line)
        word = entry.get("word", "")
        senses = entry.get("senses")
        if not senses or not re.fullmatch("[A-Za-z]{2,24}", word):
            continue
        word = word.lower()
        target = next(filter(None, map(meant, senses)), None)
        if target and target != word:
            targets.setdefault(word, target)
        elif count.get(word, 999) > RAREST:
            continue
        vouched[word] = vouched.get(word, False) or any(map(ordinary, senses))
    for word, good in sorted(vouched.items()):
        print("+" + word if good else "-" + word + ("=" + targets[word] if word in targets else ""))
