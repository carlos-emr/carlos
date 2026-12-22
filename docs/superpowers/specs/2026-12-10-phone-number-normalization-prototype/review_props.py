"""Throwaway reference, not product code. Run from anywhere; reads the BC migrations by default.
Final review: does the document's order of operations give the same BC results as the prototype,
and can two fixes ever read one value as two different numbers?  Throwaway."""
import sys, os, re, collections, random
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
BC = [os.path.join(ROOT, "database", "mysql", "migration", "bc", f) for f in
      ("V1.0.2__bc_data.sql", "V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql")]

def bc_sql():
    parts = []
    for filename in sys.argv[1:] or BC:
        with open(filename, encoding="utf-8", errors="replace") as source:
            parts.append(source.read())
    return "".join(parts)

sys.path.insert(0, HERE)
import seedscan_lib as L, rules17 as r, rules13, rules15, rules16
def whole(text, kind):
    """A whole number by the reader alone (document: rules 4-13), no completion, no taking out."""
    st,out,why = r.read(text, kind)
    return out if st=="NUMBER" else None
def fix_results(raw, kind, region=None):
    """Every fix tried by itself; {fix letter: stored}"""
    res = {}
    s = r.fold(raw)
    for name, fixed in rules13.typo_candidates(raw, kind):
        if fixed is None: continue
        if name[0]=="C" and kind!="phone": continue
        w = whole(fixed, kind)
        if not w: continue
        d0=re.sub(r"[^0-9]","",s); d1=re.sub(r"[^0-9]","",fixed)
        if name[0] in "ABCG" and d0!=d1: continue
        res.setdefault(name[0], set()).add(w)
    v = rules15.vanity(raw, kind)
    if v and whole(v, kind): res.setdefault("I", set()).add(whole(v, kind))
    m = rules16.J.fullmatch(s)
    if m and kind=="phone":
        w = whole((m.group(1) or "")+m.group(2), kind)
        if w: res.setdefault("J", set()).add(w+";ext="+m.group(3))
    k = r.fix_k(raw, kind, region)
    if k: res.setdefault("K", set()).add(k)
    l = r.fix_l(raw, kind)
    if l: res.setdefault("L", set()).add(l)
    return res
def doc_convert(raw, kind, area, region):
    """The document's order: reader, fixes (one, never combined, never before completion), completion, taking out."""
    st,out,why = r.read(raw, kind)
    if st in ("NUMBER","EMPTY"): return (st,out,None)
    s=r.fold(raw)
    if re.sub(r"\s+"," ",s).strip().lower() in rules16.PLACEHOLDER_PHRASES: return ("EMPTY","",None)
    if re.fullmatch(r"[0xX \-.()]+", s) and re.search(r"[0xX]", s): return ("EMPTY","",None)
    fr = fix_results(raw, kind, region)
    vals = set().union(*fr.values()) if fr else set()
    if len(vals)==1: return ("NUMBER", next(iter(vals)), "fix "+"".join(sorted(fr)))
    if len(vals)>1: return ("CONFLICT", "", str(fr))
    st2 = r.convert_w(raw, kind, area)      # completion, taking out, fax C/J
    if st2[3] and st2[3][0] in "ABDEGI": # prototype combined a fix with something else
        return ("PROTO-COMBINED", st2[1], st2[3])
    return st2[:3]
if __name__=="__main__":
    sql=bc_sql()
    F={'billingreferral':{'phone':'phone','fax':'fax'},'pharmacyInfo':{'phone1':'phone','phone2':'phone','fax':'fax'},'professionalSpecialists':{'phone':'phone','fax':'fax','privatePhoneNumber':'phone','cellPhoneNumber':'phone','pagerNumber':'phone'}}
    def region(t,row):
        c=((row.get('country') if t=='billingreferral' else (row.get('address') or '').rsplit(',',1)[-1]) or '').strip().lower()
        return r.COUNTRY_NAMES.get(c)
    vals=[]
    for t,cols in F.items():
        for row in L.statements(sql,t):
            if '__bad__' in row: continue
            for col,k in cols.items():
                v=row.get(col)
                if v and v.strip(): vals.append((v,k,region(t,row)))
    for area in (None,"604"):
        diff=collections.Counter(); ex=[]; conf=[]; multi=0
        for v,k,reg in vals:
            p=r.convert_x(v,k,area,reg); d=doc_convert(v,k,area,reg)
            if d[0]=="CONFLICT": conf.append((v,k,d[2]))
            fr=fix_results(v,k,reg)
            if len(fr)>1: multi+=1
            if (p[0],p[1])!=(d[0],d[1]):
                diff[(p[0],d[0])]+=1
                if len(ex)<25: ex.append((v,k,p,d))
        print("area",area,"values",len(vals),"prototype vs document order differences:",dict(diff),"| values two fixes both read:",multi,"| conflicts:",len(conf))
        for e in ex: print("   ",e)
        for c in conf[:10]: print("   CONFLICT",c)
    # generated: typed styles with one or two slips
    random.seed(7); n=0; conf=0; multi=0; exs=[]
    seps=["-"," ",".","=","_","`",""]; labels=[""," x"," ext "," ex "," loc "," #","-",", "," "]
    pre=["","1-","+1 ","T: ","Tel: ","00","001 ","F: ","905-","604-","416-","250-"]
    for i in range(200000):
        a=random.choice(["604","778","250","416","905","800","888","236"]); e=str(random.randint(200,999)); l="%04d"%random.randint(0,9999)
        v=random.choice(pre)+a+random.choice(seps)+e+random.choice(seps)+l
        lab=random.choice(labels)
        if lab or random.random()<0.3: v+=lab+str(random.randint(1,10**random.randint(1,6)))
        if random.random()<0.05: v=v.replace(l, random.choice(["FLOW","CELL","HOME","AB12"]))
        k=random.choice(["phone","phone","fax"]); n+=1
        fr=fix_results(v,k,None)
        if len(fr)>1:
            multi+=1
            if len(set().union(*fr.values()))>1:
                conf+=1
                if len(exs)<12: exs.append((v,k,fr))
    print("generated",n,"values two fixes both read:",multi,"| read as different numbers:",conf)
    for e in exs: print("   ",e)
