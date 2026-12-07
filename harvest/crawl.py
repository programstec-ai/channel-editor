import json, time, urllib.parse, urllib.request, sys, os

UA = "ChannelEditorDict/1.0 (offline dictionary build; contact: none)"
API = "https://en.wikipedia.org/w/api.php"

def get(params):
    params = dict(params); params["format"] = "json"
    url = API + "?" + urllib.parse.urlencode(params)
    for attempt in range(3):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=30) as r:
                return json.load(r)
        except Exception as e:
            time.sleep(1.5 * (attempt + 1))
    return {}

roots = ["Category:Television channels", "Category:Radio stations",
         "Category:Television networks", "Category:Satellite television"]
seen_cats, queue, depth = set(), [(c, 0) for c in roots], 0
cats = []
while queue:
    c, d = queue.pop(0)
    if c in seen_cats: continue
    seen_cats.add(c); cats.append((c, d))
    if d >= 3: continue
    cont = {}
    while True:
        p = {"action": "query", "list": "categorymembers", "cmtitle": c,
             "cmtype": "subcat", "cmlimit": "500"}
        p.update(cont)
        j = get(p)
        for m in j.get("query", {}).get("categorymembers", []):
            t = m["title"]
            if t not in seen_cats: queue.append((t, d + 1))
        if "continue" in j: cont = j["continue"]
        else: break
        if len(seen_cats) > 4000: break
    if len(seen_cats) > 4000: break
print("categories", len(cats), flush=True)

pairs = {}
pages = 0
t0 = time.time()
for c, d in cats:
    if pages > 45000 or time.time() - t0 > 600: break
    cont = {}
    while True:
        p = {"action": "query", "generator": "categorymembers", "gcmtitle": c,
             "gcmtype": "page", "gcmlimit": "500", "prop": "langlinks", "lllang": "ar"}
        p.update(cont)
        j = get(p)
        for pid, page in j.get("query", {}).get("pages", {}).items():
            pages += 1
            t = page.get("title", "")
            for ll in page.get("langlinks", []) or []:
                if ll.get("lang") == "ar":
                    pairs[t] = ll.get("*", "")
        if "continue" in j: cont = j["continue"]
        else: break
    if len(pairs) % 2000 < 50:
        print("pairs", len(pairs), "pages", pages, "cats", cats.index((c,d)), flush=True)

with open("/tmp/harvest/pairs.tsv", "w", encoding="utf-8") as f:
    for k in sorted(pairs):
        f.write("%s\t%s\n" % (k, pairs[k]))
print("DONE pairs", len(pairs), "pages", pages, "secs", int(time.time() - t0))
