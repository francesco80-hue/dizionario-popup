import gzip, json, sys, unicodedata
from pathlib import Path

POS_MAP = {
    'noun': 'sost.', 'verb': 'verbo', 'adj': 'agg.', 'adv': 'avv.',
    'pron': 'pron.', 'prep': 'prep.', 'conj': 'cong.', 'intj': 'inter.',
    'num': 'num.', 'article': 'art.', 'name': 'nome proprio'
}

def norm(s):
    s = unicodedata.normalize('NFD', s.casefold().strip())
    return ''.join(c for c in s if unicodedata.category(c) != 'Mn').replace("’", "'")

def clean(v):
    return ' '.join(str(v or '').split()).strip()

def main(src, dst):
    opener = gzip.open if str(src).endswith('.gz') else open
    rows = {}
    deferred_aliases = []

    with opener(src, 'rt', encoding='utf-8') as f:
        for line in f:
            try:
                obj = json.loads(line)
            except Exception:
                continue
            if obj.get('lang_code') != 'it':
                continue
            word = clean(obj.get('word'))
            if not word or len(word) > 80:
                continue
            key = norm(word)
            if not key:
                continue

            defs, syns, exs = [], [], []
            is_only_form_of = True

            for sense in obj.get('senses') or []:
                if not isinstance(sense, dict):
                    continue
                form_of_list = sense.get('form_of') or []
                for f_obj in form_of_list:
                    target = clean(f_obj.get('word') if isinstance(f_obj, dict) else f_obj)
                    t_key = norm(target)
                    if t_key and t_key != key:
                        deferred_aliases.append((word, t_key))

                has_gloss = False
                for g_key in ('glosses', 'raw_glosses'):
                    vals = sense.get(g_key, [])
                    if isinstance(vals, list):
                        for val in vals:
                            txt = clean(val if isinstance(val, str) else (val.get('gloss') or val.get('text') if isinstance(val, dict) else ''))
                            if txt and not form_of_list:
                                defs.append(txt)
                                has_gloss = True
                if has_gloss:
                    is_only_form_of = False

                for s_item in sense.get('synonyms') or []:
                    s_word = clean(s_item.get('word') if isinstance(s_item, dict) else s_item)
                    if s_word and s_word not in syns:
                        syns.append(s_word)

                for e_item in sense.get('examples') or []:
                    e_txt = clean(e_item.get('text') if isinstance(e_item, dict) else e_item)
                    if e_txt and e_txt not in exs:
                        exs.append(e_txt)

            if is_only_form_of and not defs:
                continue
            if not defs:
                continue

            aliases = []
            for form in obj.get('forms') or []:
                if isinstance(form, dict):
                    f_val = clean(form.get('form'))
                    if f_val and norm(f_val) != key and f_val not in aliases:
                        aliases.append(f_val)

            extra = []
            for sound in obj.get('sounds') or []:
                if isinstance(sound, dict) and sound.get('ipa'):
                    extra.append(f"Pronuncia: {clean(sound['ipa'])}")
                    break
            etym = clean(obj.get('etymology_text'))
            if etym:
                extra.append(f"Etimologia: {etym[:300]}")

            pos_label = POS_MAP.get(obj.get('pos', ''), obj.get('pos', ''))
            def_text = ' • '.join(dict.fromkeys(defs))[:5000]

            if key in rows:
                prev = rows[key]
                if pos_label and pos_label not in prev['pos'].split(', '):
                    prev['pos'] = f"{prev['pos']}, {pos_label}".strip(', ')
                tagged = f"[{pos_label}] {def_text}" if pos_label else def_text
                prev['definition'] = ' • '.join(dict.fromkeys((prev['definition'] + ' • ' + tagged).split(' • ')))[:6000]
                prev['synonyms'] = list(dict.fromkeys(prev['synonyms'] + syns))[:20]
                prev['examples'] = list(dict.fromkeys(prev['examples'] + exs))[:5]
                prev['aliases'] = list(dict.fromkeys(prev['aliases'] + aliases))[:120]
                if extra and not prev['encyclopedia']:
                    prev['encyclopedia'] = ' | '.join(extra)
            else:
                rows[key] = {
                    'word': word,
                    'pos': pos_label,
                    'definition': def_text,
                    'synonyms': syns[:20],
                    'examples': exs[:5],
                    'encyclopedia': ' | '.join(extra),
                    'aliases': aliases[:120]
                }

    for alias_word, target_key in deferred_aliases:
        if target_key in rows and alias_word not in rows[target_key]['aliases']:
            rows[target_key]['aliases'].append(alias_word)

    Path(dst).parent.mkdir(parents=True, exist_ok=True)
    with open(dst, 'w', encoding='utf-8') as out:
        json.dump(list(rows.values()), out, ensure_ascii=False, separators=(',', ':'))
    print(f'Voci create: {len(rows):,}')
    print(f'Dimensione: {Path(dst).stat().st_size / 1024 / 1024:.1f} MB')

if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit('Uso: convert_wiktextract.py INPUT.jsonl[.gz] OUTPUT.json')
    main(sys.argv[1], sys.argv[2])
