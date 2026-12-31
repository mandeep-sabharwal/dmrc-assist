# Writes assets/platforms.txt. d=+1 means travelling forwards along the line's list in network.txt.
rows = [l.strip().split('|') for l in open('app/src/main/assets/network.txt') if l.strip() and l[0] != '#']
L = {r[0]: (r[1], [s.split('@')[0] for s in r[5].split(';')], r[4] == '1') for r in rows}
data = {
 'Rajiv Chowk': 'yellow+1 yellow-2 blue+3 blue-4',
 'Central Secretariat': 'yellow+1 yellow-2 violet+3 violet-4',
 'Mandi House': 'blue+1 blue-2 violet+3 violet-4',
 'Kashmere Gate': 'yellow+1 yellow-2 red+3 red-4 violet+5',
 'Hauz Khas': 'yellow+1 yellow-2 magenta-3 magenta+4',
 'Botanical Garden': 'blue+1 blue-2 magenta+4',
 'Kirti Nagar': 'blue+1 blue-2 green_k+3',
 'Inderlok': 'red+1 red-2 green+3or4',
 'Janakpuri West': 'blue+1 blue-2 magenta-3 magenta_k+4',
 'Rajouri Garden': 'blue+1 blue-2 pink+3 pink-4',
 'Dilli Haat - INA': 'yellow+1 yellow-2 pink+3 pink-4',
 'Lajpat Nagar': 'violet+1 violet-2 pink+3 pink-4',
 'Kalkaji Mandir': 'violet+1 violet-2 magenta-3 magenta+4',
 'Azadpur': 'yellow+1 yellow-2 pink+3 pink-4',
 'Netaji Subhash Place': 'red+1 red-2 pink+3 pink-4',
 'Anand Vihar': 'blue_v+1 blue_v-2 pink+3 pink-4',
 'Welcome': 'red+1 red-2 pink+3 pink-4',
 'Mayur Vihar-I': 'blue+1 blue-2 pink+3 pink-4',
 'Karkarduma': 'blue_v+1 blue_v-2 pink+3 pink-4',
 'Yamuna Bank': 'blue+1 blue-2or4 blue_v+3',
 'Ashok Park Main': 'green+1 green-2',
}
import re
out = ['# station|line|next station in that direction|platform   (source: Wikipedia station pages, Dec 2026)']
for st, spec in data.items():
    for item in spec.split():
        lid, sign, pf = re.match(r'([a-z_]+)([+-])(.+)', item).groups()
        name, stops, loop = L[lid]
        i = stops.index(st) + (1 if sign == '+' else -1)
        if loop: i %= len(stops)
        assert 0 <= i < len(stops), (st, item)
        out.append(f'{st}|{name}|{stops[i]}|{pf.replace("or", " or ")}')
open('app/src/main/assets/platforms.txt', 'w').write('\n'.join(out) + '\n')
print(len(out) - 1, 'platform entries,', len(data), 'stations')
