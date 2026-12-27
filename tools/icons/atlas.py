"""Rebuild the checked-in alpha atlas. Inputs: resvg-py and @tabler/icons 3.61.0 (MIT).
Run from the root with python tools/icons/atlas.py PATH_TO_UNPACKED_TABLER_PACKAGE.
Each 64 px cell holds a 48 px drawing with an 8 px guard for texture filtering.
"""
from pathlib import Path
import sys
import shutil
import resvg_py

folder = Path(__file__).parent
package = Path(sys.argv[1])
root = Path(sys.argv[2]) if len(sys.argv)>2 else Path.cwd()
art = root/'src/main/resources/assets/workutadlc'
java = root/'src/main/java/dev/workutadlc/render'
art.joinpath('textures/gui').mkdir(parents=True,exist_ok=True)
java.mkdir(parents=True,exist_ok=True)
custom = {
    'mask': 'M2 7q10 3 20 0l-2 8q-2 4-6 1l-2-2-2 2q-4 3-6-1z M6 11l2 1m10-1-2 1',
    'trace': 'M3 19 20 4 M12 4h8v8 M3 14v5h5',
    'totem': 'M9 3h6v5l-3 2-3-2z M8 12 2 9l2 5 5 2 1 5h4l1-5 5-2 2-5-6 3 M12 14v1',
    'crystal': 'M12 2 3 12l9 10 9-10z M12 2l-4 10 4 10 4-10z M3 12h18',
    'glide-target': 'M12 12 2 5l2 10 5 4 3-7 3 7 5-4 2-10-10 7z M12 2v5 M9.5 4.5h5',
    'glide': 'M12 10 2 4l2 11 5 5 3-10 3 10 5-5 2-11-10 6z M5 10l3 2m11-2-3 2',
    'mace': 'M10 6l5-4 7 7-4 5z M12 9l-9 9 3 3 9-9 M5 16l3 3 M14 4l5 5',
    'rings': 'M4 13c-5 3 0 7 8 7s13-4 8-7 M7 11c-2 1-1 4 5 4s7-3 5-4 M12 10V3m-4 4 4-4 4 4',
    'hat': 'M2 14 12 5l10 9q-10 5-20 0z M12 5v8 M8 17q4 5 8 0',
    'marker': 'M3 3l5 5m13-5-5 5m5 13-5-5M3 21l5-5 M12 11v2',
    'wings': 'M12 11 9 8 2 5q0 7 5 9H5q2 5 7 5 5 0 7-5h-2q5-2 5-9l-7 3-3 3v8 M7 11l2 1m8-1-2 1',
    'chest': 'M3 10V8a4 4 0 0 1 4-4h10a4 4 0 0 1 4 4v11H3v-9h7m4 0h7 M10 9h4v5h-4z',
    'scaffold': 'M4 3v18M20 3v18 M3 5h18 M4 19h16 M4 5l16 14 M20 5 4 19',
    'bubbles': 'M15 9a6 6 0 1 1-12 0 6 6 0 1 1 12 0 M21 17a4 4 0 1 1-8 0 4 4 0 1 1 8 0 M7 8l1-1',
    'blink': 'M13 2 5 13h6l-1 9 9-12h-7z M3 6h3M17 18h4',
}
entries=[line.split() for line in (folder/'mapping.txt').read_text(encoding='utf-8-sig').splitlines() if line.strip()]
assert len({k for k,_ in entries}) == len(entries) <= 128
svg=['<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="512" fill="none" stroke="#fff" stroke-linecap="round" stroke-linejoin="round">']
modules=[]
ui=[]
for index,(key,name) in enumerate(entries):
    if key == '-':  # Keep unused atlas slots so later indices stay stable.
        continue
    if name.startswith('@'):
        body=f'<path d="{custom[name[1:]]}"/>'
    else:
        source=(package/'icons/outline'/f'{name}.svg').read_text(encoding='utf-8')
        body=source.split('>',1)[1].split('</svg>')[0]
    weight = 2.45 if key in ['CHECK','CLOSE','CHEVRON_UP','CHEVRON_DOWN'] else 1.95
    svg.append(f'<g transform="translate({index%16*64+8} {index//16*64+8}) scale(2)" stroke-width="{weight}">{body}</g>')
    if key.isupper():
        ui.append(f'    {key}({index})')
    else:
        modules.append(f'            Map.entry("{key}", {index})')
svg.append('</svg>')
png = resvg_py.svg_to_bytes(svg_string=''.join(svg))
(art/'textures/gui/symbols.png').write_bytes(png)
shutil.copyfile(package/'LICENSE',art/'LICENSE-Tabler.txt')
(java/'PulseIcon.java').write_text('''package dev.workutadlc.render;

/** Atlas entries generated from tools/icons/mapping.txt. */
public enum PulseIcon {
''' + ',\n'.join(ui) + ''';

    final int cell;

    PulseIcon(int cell) {
        this.cell = cell;
    }
}
''',encoding='utf-8')
(java/'ModuleIcons.java').write_text('''package dev.workutadlc.render;

import java.util.Map;

/** Atlas entries generated from tools/icons/mapping.txt. */
public final class ModuleIcons {
    private ModuleIcons() {}

    private static final Map<String, Integer> ICONS = Map.ofEntries(
''' + ',\n'.join(modules) + '''
    );

    public static boolean hasIcon(String id) { return ICONS.containsKey(id); }

    public static void draw(PulseDrawContext ctx, String id, float cx, float cy, float size, int tint) {
        ctx.drawSymbol(ICONS.getOrDefault(id, PulseIcon.MISC.cell), cx, cy, size, tint);
    }
}
''',encoding='utf-8')
print(f'{len(modules)} modules, {len(ui)} controls, {len(png)} bytes')
