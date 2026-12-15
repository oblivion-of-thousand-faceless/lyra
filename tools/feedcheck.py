import sys, subprocess, re, xml.etree.ElementTree as ET
from email.utils import parsedate_to_datetime
from datetime import datetime, timezone

UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36 feedcheck/1.0"

def fetch(url):
    p = subprocess.run(["curl","-sSL","-A",UA,"--max-time","25","-w","\n__STATUS__%{http_code}__URL__%{url_effective}__CT__%{content_type}","-o","-",url],capture_output=True)
    out = p.stdout
    m = re.search(rb"__STATUS__(\d+)__URL__(.*?)__CT__(.*)$", out, re.S)
    if not m:
        return None, None, None, out, p.stderr.decode(errors="replace")[:200]
    body = out[:m.start()]
    return int(m.group(1)), m.group(2).decode(), m.group(3).decode(), body, ""

def parse_date(s):
    s = s.strip()
    for f in (None,):
        try: return parsedate_to_datetime(s)
        except Exception: pass
    try:
        return datetime.fromisoformat(s.replace("Z","+00:00"))
    except Exception:
        pass
    m = re.match(r"(\d{4}-\d{2}-\d{2})", s)
    if m:
        return datetime.fromisoformat(m.group(1)).replace(tzinfo=timezone.utc)
    return None

def analyze(body):
    try:
        root = ET.fromstring(body.lstrip())
    except Exception as e:
        return None
    tag = root.tag.split('}')[-1]
    items=[]; dates=[]; titles=[]
    if tag=="rss" or tag=="RDF":
        items = [e for e in root.iter() if e.tag.split("}")[-1]=="item"]
        for it in items:
            d = next((c for c in it if c.tag.split("}")[-1] in ("pubDate","date")), None)
            if d is not None and d.text: dates.append(parse_date(d.text))
            t = next((c for c in it if c.tag.split("}")[-1]=="title"), None)
            if t is not None and t.text: titles.append(t.text.strip())
        kind = "RSS"
    elif tag=="feed":
        ns={"a":"http://www.w3.org/2005/Atom"}
        items = root.findall("a:entry",ns)
        for it in items:
            d = it.find("a:published",ns)
            if d is None: d = it.find("a:updated",ns)
            if d is not None and d.text: dates.append(parse_date(d.text))
            t = it.find("a:title",ns)
            if t is not None and t.text: titles.append(t.text.strip())
        kind="Atom"
    else:
        return None
    dates=[d for d in dates if d]
    for i,d in enumerate(dates):
        if d.tzinfo is None: dates[i]=d.replace(tzinfo=timezone.utc)
    newest = max(dates).strftime("%Y-%m-%d") if dates else "?"
    oldest = min(dates).strftime("%Y-%m-%d") if dates else "?"
    return kind, len(items), newest, oldest, titles[:2]

for url in [l.strip() for l in sys.stdin if l.strip() and not l.startswith("#")]:
    st, eff, ct, body, err = fetch(url)
    if st is None:
        print(f"ERR  | {url} | curl error: {err.strip()}"); continue
    res = analyze(body) if body else None
    if res:
        kind,n,newest,oldest,titles = res
        print(f"OK   | {url} | HTTP {st} | {kind} | items={n} | newest={newest} oldest={oldest} | {titles[0][:70] if titles else ''}")
    else:
        snippet = body[:80].decode(errors="replace").replace("\n"," ")
        print(f"NOFD | {url} | HTTP {st} | ct={ct.split(';')[0]} | eff={eff if eff!=url else '-'} | {snippet}")
