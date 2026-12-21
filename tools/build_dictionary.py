#!/usr/bin/env python3
"""Build a rich, indexed SQLite dictionary from Kaikki/Wiktextract JSONL."""
import gzip
import json
import re
import sqlite3
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "build-data" / "itwiktionary.jsonl.gz"
CURATED = ROOT / "app" / "src" / "main" / "assets" / "dictionary-curated.json"
OUTPUT = ROOT / "app" / "src" / "main" / "assets" / "dictionary.db"

POS_MAP = {
    "noun": "sost.",
    "verb": "verbo",
    "adj": "agg.",
    "adv": "avv.",
    "pron": "pron.",
    "prep": "prep.",
    "conj": "cong.",
    "intj": "inter.",
    "num": "num.",
    "article": "art.",
    "name": "nome proprio",
}

def clean(value):
    return re.sub(r"\s+", " ", str(value or "")).strip()

def fold(value):
    value = unicodedata.normalize("NFD", clean(value).lower())
    value = "".join(ch for ch in value if unicodedata.category(ch) != "Mn")
    return value.replace("’", "'").strip()

def words(items, limit=20):
    out = []
    for item in items or []:
        word = clean(item.get("word") if isinstance(item, dict) else item)
        if word and word not in out:
            out.append(word)
        if len(out) >= limit:
            break
    return out

def main():
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    if OUTPUT.exists():
        OUTPUT.unlink()

    db = sqlite3.connect(OUTPUT)
    db.execute("PRAGMA journal_mode=OFF")
    db.execute("PRAGMA synchronous=OFF")
    db.execute("""CREATE TABLE entries (
        id INTEGER PRIMARY KEY,
        word TEXT NOT NULL,
        word_key TEXT NOT NULL UNIQUE,
        pos TEXT NOT NULL,
        definition TEXT NOT NULL,
        synonyms TEXT NOT NULL,
        examples TEXT NOT NULL,
        encyclopedia TEXT NOT NULL
    )""")
    db.execute("CREATE INDEX idx_entries_word_key ON entries(word_key)")
    db.execute("""CREATE TABLE aliases (
        alias_key TEXT NOT NULL,
        entry_id INTEGER NOT NULL,
        UNIQUE(alias_key, entry_id),
        FOREIGN KEY(entry_id) REFERENCES entries(id)
    )""")
    db.execute("CREATE INDEX idx_aliases_key ON aliases(alias_key)")

    # Raccoglie e fonde i dati in memoria per non perdere le omonimie (es. nome + aggettivo)
    entries = {}
    deferred_aliases = []  # (alias_key, target_word_key)

    def merge_entry(item):
        word = clean(item.get("word"))
        key = fold(word)
        if not word or not key:
            return False

        raw_pos = clean(item.get("pos"))
        pos_label = POS_MAP.get(raw_pos, raw_pos)
        definition = clean(item.get("definition"))
        syns = item.get("synonyms") or []
        exs = item.get("examples") or []
        encyc = clean(item.get("encyclopedia"))
        aliases = item.get("aliases") or []

        if key not in entries:
            entries[key] = {
                "word": word,
                "pos_list": [pos_label] if pos_label else [],
                "defs": [definition] if definition else [],
                "synonyms": list(dict.fromkeys(syns)),
                "examples": list(dict.fromkeys(exs)),
                "encyclopedia": [encyc] if encyc else [],
                "aliases": set(fold(a) for a in aliases if fold(a) and fold(a) != key),
            }
            return True
        else:
            rec = entries[key]
            if pos_label and pos_label not in rec["pos_list"]:
                rec["pos_list"].append(pos_label)
            if definition:
                prefixed_def = f"[{pos_label}] {definition}" if pos_label else definition
                if prefixed_def not in rec["defs"] and definition not in rec["defs"]:
                    rec["defs"].append(prefixed_def)
            for s in syns:
                if s not in rec["synonyms"] and len(rec["synonyms"]) < 20:
                    rec["synonyms"].append(s)
            for e in exs:
                if e not in rec["examples"] and len(rec["examples"]) < 5:
                    rec["examples"].append(e)
            if encyc and encyc not in rec["encyclopedia"]:
                rec["encyclopedia"].append(encyc)
            for a in aliases:
                ak = fold(a)
                if ak and ak != key:
                    rec["aliases"].add(ak)
            return False

    # 1. Carica dizionario curato
    if CURATED.exists():
        curated = json.loads(CURATED.read_text(encoding="utf-8"))
        for item in curated:
            merge_entry(item)

    # 2. Carica dump Kaikki / Wiktextract
    imported = 0
    if SOURCE.exists():
        with gzip.open(SOURCE, "rt", encoding="utf-8") as stream:
            for line in stream:
                try:
                    item = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if item.get("lang_code") != "it":
                    continue

                word = clean(item.get("word"))
                key = fold(word)
                if not word or not key:
                    continue

                glosses, examples, synonyms = [], [], []
                is_only_form_of = True

                for sense in item.get("senses") or []:
                    # Controlla se è una voce di rimando (es. forma coniugata -> infinito)
                    form_of_list = sense.get("form_of") or []
                    for f_obj in form_of_list:
                        target = clean(f_obj.get("word") if isinstance(f_obj, dict) else f_obj)
                        t_key = fold(target)
                        if t_key and t_key != key:
                            deferred_aliases.append((key, t_key))

                    sense_glosses = sense.get("glosses") or sense.get("raw_glosses") or []
                    if sense_glosses and not form_of_list:
                        is_only_form_of = False

                    for gloss in sense_glosses:
                        value = clean(gloss)
                        # Evita di mettere come definizione principale solo "prima persona singolare di..."
                        if value and value not in glosses and not form_of_list:
                            glosses.append(value)

                    for example in sense.get("examples") or []:
                        value = clean(example.get("text") if isinstance(example, dict) else example)
                        if value and value not in examples:
                            examples.append(value)

                    synonyms.extend(words(sense.get("synonyms"), 20))

                # Se la voce serve solo come forma flessa di un altro lemma, l'abbiamo già salvata come alias
                if is_only_form_of and not glosses:
                    continue

                if not glosses:
                    continue

                forms = []
                for form in item.get("forms") or []:
                    if isinstance(form, dict):
                        f_val = clean(form.get("form"))
                        if f_val and f_val not in forms:
                            forms.append(f_val)

                # Estrae IPA ed etimologia per arricchire la scheda
                extra_info = []
                for sound in item.get("sounds") or []:
                    if isinstance(sound, dict) and sound.get("ipa"):
                        extra_info.append(f"Pronuncia: {clean(sound['ipa'])}")
                        break
                etym = clean(item.get("etymology_text"))
                if etym:
                    extra_info.append(f"Etimologia: {etym[:300]}")

                raw_pos = clean(item.get("pos"))
                pos_label = POS_MAP.get(raw_pos, raw_pos)
                numbered_defs = " • ".join(glosses[:8])

                row = {
                    "word": word,
                    "pos": pos_label,
                    "definition": numbered_defs,
                    "synonyms": list(dict.fromkeys(synonyms))[:20],
                    "examples": examples[:5],
                    "encyclopedia": " | ".join(extra_info),
                    "aliases": forms[:120],
                }
                if merge_entry(row):
                    imported += 1

    # 3. Scrittura su SQLite
    key_to_id = {}
    for key, rec in entries.items():
        pos_str = ", ".join(rec["pos_list"])
        def_str = " • ".join(rec["defs"][:10])
        encyc_str = " | ".join(rec["encyclopedia"][:2])
        cur = db.execute(
            "INSERT INTO entries(word,word_key,pos,definition,synonyms,examples,encyclopedia) VALUES(?,?,?,?,?,?,?)",
            (
                rec["word"],
                key,
                pos_str,
                def_str,
                json.dumps(rec["synonyms"], ensure_ascii=False),
                json.dumps(rec["examples"], ensure_ascii=False),
                encyc_str,
            ),
        )
        entry_id = cur.lastrowid
        key_to_id[key] = entry_id
        for ak in rec["aliases"]:
            db.execute("INSERT OR IGNORE INTO aliases(alias_key,entry_id) VALUES(?,?)", (ak, entry_id))

    # 4. Collega gli alias esterni (form_of) ai lemmi principali
    for alias_key, target_key in deferred_aliases:
        target_id = key_to_id.get(target_key)
        if target_id and alias_key != target_key:
            db.execute("INSERT OR IGNORE INTO aliases(alias_key,entry_id) VALUES(?,?)", (alias_key, target_id))

    db.commit()
    total = db.execute("SELECT COUNT(*) FROM entries").fetchone()[0]
    aliases_count = db.execute("SELECT COUNT(*) FROM aliases").fetchone()[0]
    db.execute("ANALYZE")
    db.commit()
    db.close()
    print(f"Creato database offline: {total} voci ({imported} importate), {aliases_count} forme indicizzate.")
    print(f"Dimensione database: {OUTPUT.stat().st_size / 1024 / 1024:.1f} MB")

if __name__ == "__main__":
    main()
