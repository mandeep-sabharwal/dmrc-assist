#!/usr/bin/env python3
"""Collects platform numbers, first/last trains and gates from delhimetrorail.info (personal use).

    python tools/scrape.py --test    # one page; compare with the expected values it prints
    python tools/scrape.py           # everything; safe to stop and re-run

Python 3.8+, no packages. Pages are cached in tools/cache/, one request every 2 seconds.
The site is unofficial and says its information is for personal non-commercial use.
"""
import difflib, hashlib, html, pathlib, re, sys, time, urllib.error, urllib.request, urllib.robotparser

SITE = 'https://delhimetrorail.info/'
ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / 'app/src/main/assets'
CACHE = ROOT / 'tools/cache'
AGENT = 'DMRCAssist-personal-study/1.0'
# Names in the app that the site may still list under an older or shorter name.
ALIASES = {
    'Millennium City Centre Gurugram': ['HUDA City Centre'], 'Seva Teerth': ['Udyog Bhawan'],
    'Dilli Haat - INA': ['INA', 'Dilli Haat INA'], 'Noida Electronic City': ['Noida Electronic City', 'Electronic City'],
    'Shaheed Sthal (New Bus Adda)': ['Shaheed Sthal', 'New Bus Adda'], 'Raja Nahar Singh (Ballabhgarh)': ['Raja Nahar Singh'],
    'Ramakrishna Ashram Marg': ['R K Ashram Marg'], 'Madhuban Chowk': ['Pitampura'],
    'Major Mohit Sharma Rajendra Nagar': ['Major Mohit Sharma', 'Rajendra Nagar'],
    'Barakhamba Road': ['Barakhamba'], 'Delhi Cantonment': ['Delhi Cantt'], 'Ghevra': ['ghevra-metro-station'],
    'IIT': ['IIT Delhi'], 'Jasola Apollo': ['jasola'], 'Harkesh Nagar Okhla': ['okhla'], 'Maujpur - Babarpur': ['Maujpur'],
    'Mayur Vihar-I': ['mayur-vihar-phase-1'], 'Shree Ram Mandir Mayur Vihar': ['mayur-vihar-pocket-i'],
    'Sarai Kale Khan - Nizamuddin': ['sarai-kale-khan-hazrat-nizamuddin'], 'Sector 28': ['sector-28-faridabad'],
    'Supreme Court': ['supreme-court-pragati-maidan'], 'Tughlakabad Station': ['Tughlakabad'],
    'East Vinod Nagar - Mayur Vihar-II': ['vinod-nagar-east'], 'Punjabi Bagh East': ['punjabi-bagh'],
    'Indira Gandhi International Airport': ['IGI Airport'], 'Delhi Aerocity': ['Aerocity'],
}
robots = None
last = 0.0


def fetch(url):
    global robots, last
    CACHE.mkdir(exist_ok=True)
    saved = CACHE / (hashlib.sha1(url.encode()).hexdigest() + '.html')
    if saved.exists():
        return saved.read_text(encoding='utf-8')
    if robots is None:
        robots = urllib.robotparser.RobotFileParser(SITE + 'robots.txt')
        robots.read()
    if not robots.can_fetch(AGENT, url):
        sys.exit('robots.txt does not allow ' + url + ' - stopping.')
    time.sleep(max(0, last + 2 - time.time()))
    last = time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': AGENT}), timeout=30) as r:
            page = r.read().decode('utf-8', 'replace')
    except urllib.error.HTTPError as e:
        if e.code in (403, 429):
            sys.exit(f'The site refused the request ({e.code}). Stopping; try again another day.')
        raise
    saved.write_text(page, encoding='utf-8')
    return page


def text_of(fragment):
    fragment = re.sub(r'(?is)<(script|style).*?</\1>', ' ', fragment)
    return ' '.join(html.unescape(re.sub(r'<[^>]+>', ' ', fragment)).split())


def norm(name):
    return re.sub(r'[^a-z0-9]', '', name.lower().replace('delhi metro station', '').replace('centre', 'center'))


def station_table(page):
    """Normalised name -> the site's URL slug, from the station drop-down every journey page carries."""
    table = {}
    for slug, label in re.findall(r"<option value='([a-z0-9-]+?)-delhi-metro-station'[^>]*>([^<]*)", page):
        table[norm(html.unescape(label))] = slug
        table.setdefault(norm(slug), slug)
    return table


def match(name, table):
    wanted = [norm(n) for n in [name] + ALIASES.get(name, []) + [name.split(' (')[0]]]
    for w in wanted:
        if w in table:
            return table[w]
    for w in wanted:
        close = difflib.get_close_matches(w, table, 1, 0.9)
        # Never let "Sector 8" match "Sector 9".
        if close and re.findall(r'\d+', close[0]) == re.findall(r'\d+', w):
            return table[close[0]]
    return None


def pair_url(a, b):
    return f'{SITE}{a}-delhi-metro-station-to-{b}-delhi-metro-station'


def parse(page):
    # The route diagram: stations in order, with a "board" box wherever you get on a train.
    canvas = re.search(r"(?s)id='divCanvas'.*?<table", page)
    canvas = canvas.group(0) if canvas else ''
    route = re.findall(r"<a href='/([a-z0-9-]+?)-delhi-metro-station'>", canvas)
    board = re.search(r"(?s)class='board'.*?Platform\s*(\d+)", canvas)

    def time_of(label):
        m = re.search(r'<td>\s*' + label + r'\s*<td>\s*(\d{1,2}:\d{2})', page)
        return m.group(1) if m else None

    gates = {}  # station name as the site writes it -> [(gate, landmark)]
    for name, body in re.findall(r'(?s)<th>\s*Gate\s*<th>\s*([^<]*?)\s*(?:Metro Station)?\s*(<tr.*?)</table>', page):
        body = re.sub(r'\\+\s*', ' ', body)
        rows = re.findall(r'<tr>\s*<td[^>]*>\s*([^<]*?)\s*<td[^>]*>\s*([^<]*)', body)
        gates[norm(name)] = [(g, html.unescape(w).strip()) for g, w in rows
                             if w.strip().lower() not in ('', 'not available')]
    return {'route': route, 'platform': board.group(1) if board else None,
            'first': time_of('First'), 'last': time_of('Last'), 'gates': gates}


def network():
    """(station, line name, next station) for every direction a train leaves a station."""
    seen = []
    for row in (ASSETS / 'network.txt').read_text(encoding='utf-8').splitlines():
        if not row or row.startswith('#'):
            continue
        f = row.split('|')
        stops, loop = [s.split('@')[0] for s in f[5].split(';')], f[4] == '1'
        for i, s in enumerate(stops):
            for j in (i - 1, i + 1):
                if loop or 0 <= j < len(stops):
                    item = (s, f[1], stops[j % len(stops)])
                    if item not in seen:
                        seen.append(item)
    return seen


EXAMPLE = pair_url('nawada', 'uttam-nagar-east')


def test():
    d = parse(fetch(EXAMPLE))
    ok = (d['platform'] == '1' and d['first'] == '5:04' and d['last'] == '22:44'
          and [g for g, _ in d['gates'].get('nawada', [])] == ['1', '3', '4/5'])
    print('Parsed:', d)
    print('TEST PASSED - now run: python tools/scrape.py' if ok
          else 'TEST FAILED - send the file in tools/cache/ back to Claude.')


def main():
    table = station_table(fetch(EXAMPLE))
    if not table:
        sys.exit('Could not read the station list. Send the file in tools/cache/ to Claude.')
    platforms, trains, gates, missed = {}, {}, {}, []
    todo = network()
    for n, (station, line, nxt) in enumerate(todo, 1):
        print(f'[{n}/{len(todo)}] {station} -> {nxt}', flush=True)
        a, b = match(station, table), match(nxt, table)
        # The site lists the Airport Express side of New Delhi separately.
        if line == 'Airport Express':
            a, b = (x if x != 'new-delhi' else 'new-delhi-airport-express' for x in (a, b))
        if not a or not b:
            missed.append(f'site does not list: {station if not a else nxt}')
            continue
        try:
            d = parse(fetch(pair_url(a, b)))
        except (urllib.error.URLError, TimeoutError) as e:
            missed.append(f'{station} -> {nxt}: {e}')
            continue
        # Trust the page only if the site also has these two as direct neighbours.
        if d['route'][:2] != [a, b]:
            missed.append(f'site routes differently: {station} -> {nxt}')
            continue
        if d['platform']:
            platforms[(station, line, nxt)] = d['platform']
        if d['first'] and d['last']:
            trains[(station, line, nxt)] = (d['first'], d['last'])
        for name, site_name in ((station, a), (nxt, b)):
            found = d['gates'].get(norm(site_name)) or d['gates'].get(norm(name))
            if found:
                gates.setdefault(name, found)
        write(platforms, trains, gates)
    (ROOT / 'tools/missed.txt').write_text('\n'.join(sorted(set(missed))), encoding='utf-8')
    print(f'{len(platforms)} platforms, {len(trains)} train timings, gates for {len(gates)} stations. '
          f'{len(set(missed))} gaps listed in tools/missed.txt. Now rebuild the app.')


def write(platforms, trains, gates):
    clean = lambda s: s.replace('|', '/')
    (ASSETS / 'site_platforms.txt').write_text(
        ''.join(f'{s}|{l}|{n}|{p}\n' for (s, l, n), p in platforms.items()), encoding='utf-8')
    rows = [f'train|{s}|{l}|{n}|{a}|{b}\n' for (s, l, n), (a, b) in trains.items()]
    rows += [f'gate|{s}|{g}|{clean(where)}\n' for s, items in gates.items() for g, where in items]
    (ASSETS / 'site_info.txt').write_text(''.join(rows), encoding='utf-8')


if __name__ == '__main__':
    test() if '--test' in sys.argv else main()
