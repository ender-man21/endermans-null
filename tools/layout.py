"""Раскладка Purgatory для convert.py: значения по умолчанию, поиск маркеров в схеме, запись purgatory_layout.json.

Маркеры: служебные блоки, которые ставятся в litematic рядом с нужными местами; при конвертации каждый заменяется воздухом,
а его координаты попадают в purgatory_layout.json (его читает мод, см. PurgatoryData.Layout). Если маркера в схеме нет,
остаётся значение по умолчанию (DEFAULT_LAYOUT, подходит к текущей схеме).

  command_block            (1 шт.) где стоит JamatoP в кабинете (позиция его ног)
  chain_command_block      (1 шт.) куда телепортируются игроки перед ломкой пола (позиция ног)
  repeating_command_block  (1 шт.) центр арены: сюда спускается босс (позиция ног), вокруг точки появления стражей
  structure_block          (2 шт.) противоположные углы стеклянного пола, ставятся НА ОДИН БЛОК ВЫШЕ самого пола
Координаты маркеров считаются в системе схемы, к ним прибавляется PAD (поле вокруг схемы).
"""
import copy, json
import numpy as np

PAD = 48            # поле вокруг схемы (стены по периметру)
ROOF_BOTTOM = 238   # нижний слой плиты крыши схемы (камень, который заменяется бедроком); это roofUnder в раскладке
ROOF_TOP = 245      # верхний слой плиты
ENTRY_HINT = (110, 300)   # точка схемы (x, z), к которой ищется ближайшая точка входа

# Координаты холста (уже с PAD). Подходят к текущей схеме, если маркеров нет.
DEFAULT_LAYOUT = {
    'office': [321, 225, 331],
    'cell': [321, 218, 331],
    'arena': [321, 110, 331],
    'glass': {'y': 217, 'x0': 317, 'x1': 325, 'z0': 327, 'z1': 335},
    'roofUnder': ROOF_BOTTOM,
}
MARKER_POINTS = {
    'minecraft:command_block': 'office',
    'minecraft:chain_command_block': 'cell',
    'minecraft:repeating_command_block': 'arena',
}
MARKER_GLASS = 'minecraft:structure_block'
MARKER_NAMES = set(MARKER_POINTS) | {MARKER_GLASS}


def find_markers(blocks, palette, pad=PAD):
    """blocks: массив (y, z, x) индексов палитры; palette: список словарей с ключом Name.
    Возвращает раскладку: значения по умолчанию, перекрытые найденными маркерами (координаты уже с отступом pad)."""
    layout = copy.deepcopy(DEFAULT_LAYOUT)

    def where(name):
        idx = [i for i, p in enumerate(palette) if p['Name'] == name]
        if not idx:
            return np.zeros((0, 3), dtype=int)
        return np.argwhere(np.isin(blocks, idx))   # строки: y, z, x

    for name, key in MARKER_POINTS.items():
        pts = where(name)
        if len(pts) > 1:
            raise SystemExit('маркер %s должен быть один, найдено %d' % (name, len(pts)))
        if len(pts) == 1:
            y, z, x = (int(v) for v in pts[0])
            layout[key] = [x + pad, y, z + pad]
    g = where(MARKER_GLASS)
    if len(g) not in (0, 2):
        raise SystemExit('маркеров %s должно быть два (углы пола), найдено %d' % (MARKER_GLASS, len(g)))
    if len(g) == 2:
        if g[0][0] != g[1][0]:
            raise SystemExit('маркеры пола должны стоять на одной высоте')
        layout['glass'] = {'y': int(g[0][0]) - 1,
                           'x0': int(g[:, 2].min()) + pad, 'x1': int(g[:, 2].max()) + pad,
                           'z0': int(g[:, 1].min()) + pad, 'z1': int(g[:, 1].max()) + pad}
    return layout


def write_layout(path, layout):
    out = {'_comment': 'Раскладка схемы Purgatory (координаты холста). Пишет tools/convert.py (маркеры в схеме или значения по умолчанию).'}
    out.update(layout)
    with open(path, 'w', encoding='utf-8') as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
        f.write('\n')
