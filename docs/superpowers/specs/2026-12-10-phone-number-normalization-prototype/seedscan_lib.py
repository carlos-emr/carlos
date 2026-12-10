"""Prototype of the conversion rules, run over CARLOS's own BC reference data. Throwaway."""
import re, sys, collections
import phonenumbers as pn
from phonenumbers import ValidationResult as VR, Leniency

def tuples(text):
    """Yield value tuples from the text after VALUES: handles quotes, backslash and '' escapes."""
    i, n = 0, len(text)
    while i < n:
        if text[i] != '(':
            if text[i] == ';': return
            i += 1; continue
        i += 1; vals = []; cur = []; quoted = False; inq = False
        while i < n:
            c = text[i]
            if inq:
                if c == '\\': cur.append(text[i+1]); i += 2; continue
                if c == "'":
                    if i+1 < n and text[i+1] == "'": cur.append("'"); i += 2; continue
                    inq = False; i += 1; continue
                cur.append(c); i += 1; continue
            if c == "'": inq = True; quoted = True; i += 1; continue
            if c == ',' or c == ')':
                tok = ''.join(cur).strip()
                vals.append(tok if quoted else (None if tok.upper() == 'NULL' else tok))
                cur = []; quoted = False; i += 1
                if c == ')': break
                continue
            cur.append(c); i += 1
        yield vals

def statements(sql, table):
    for m in re.finditer(r"INSERT IGNORE INTO `?%s`?\s*\(([^)]*)\)\s*VALUES" % table, sql):
        cols = [c.strip().strip('`') for c in m.group(1).split(',')]
        for t in tuples(sql[m.end():]):
            if len(t) == len(cols): yield dict(zip(cols, t))
            else: yield {'__bad__': t}

