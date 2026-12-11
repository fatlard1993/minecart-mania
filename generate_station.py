#!/usr/bin/env python3
"""Generate the village railway station templates, one per village biome.

Village Builder builds these when minecart-mania is installed beside it: a covered
platform of the village's own wood beside a short stretch of line, open at both ends
for the village (or you) to extend. In the middle of the line a copper powered rail,
worked by a lever on the platform: off, it brakes and holds a cart at the platform;
on, it speeds a moving cart on its way. At the back, under the windows, benches, a chest of
railway stores and the mason's stonecutter: the mason is the one who teaches the
railway.

Format, writer and grid follow lets-cook's generate_smokehouse.py (palette entries
{id, properties}, air written into every position above the ground row so the
building carves out what it lands in). Output is byte-for-byte deterministic: the
gzip header carries no mtime and no file name, and blocks are written in sorted
order. Run from the repo root:

    python3 generate_station.py

Layout, shared by every biome (box 11 x 6 x 6):

    x: 0 .. 10                     the whole length of line and platform
    z: 0 the line, 1..3 platform, 4 back wall, 5 eave
    y: 0 ballast and deck, 1 rails, 4 canopy, 5 ridge

    line z=0:      rail x0..4, COPPER POWERED RAIL x5, rail x6..10; lever at (5,1,1)
    back row z=3:  bench bench . STONECUTTER . CHEST . bench
"""

import gzip, io, os, struct

OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)),
	'src/main/resources/data/minecart-mania-justfatlard/structure')

# The DataVersion of the target game's own village templates, whose palette
# entries are {id, properties}: this writes the format the game itself writes.
DATA_VERSION = 5136

LOOT = 'minecart-mania-justfatlard:chests/station'
COPPER_POWERED_RAIL = 'minecart-mania-justfatlard:copper_powered_rail'


# -- NBT writer -----------------------------------------------------------

class NBTWriter:
	def __init__(self):
		self.buf = io.BytesIO()

	def write_byte(self, v):  self.buf.write(struct.pack('b', v))
	def write_int(self, v):   self.buf.write(struct.pack('>i', v))

	def write_string(self, s):
		encoded = s.encode('utf-8')
		self.buf.write(struct.pack('>H', len(encoded)))
		self.buf.write(encoded)

	def write_named_tag(self, tag_type, name, value):
		self.write_byte(tag_type)
		self.write_string(name)
		self._write_payload(tag_type, value)

	def _write_payload(self, tag_type, value):
		if tag_type == 1:   self.write_byte(value)
		elif tag_type == 3: self.write_int(value)
		elif tag_type == 8: self.write_string(value)
		elif tag_type == 9:
			list_type, items = value
			self.write_byte(list_type)
			self.write_int(len(items))
			for item in items:
				self._write_payload(list_type, item)
		elif tag_type == 10:
			for child in value:
				self.write_named_tag(*child)
			self.write_byte(0)
		else:
			raise ValueError('unsupported tag type %d' % tag_type)


def write_structure(path, size, palette, blocks):
	root = [
		(3, 'DataVersion', DATA_VERSION),
		(9, 'size', (3, list(size))),
		(9, 'palette', (10, palette)),
		(9, 'blocks', (10, blocks)),
		(9, 'entities', (10, [])),
	]
	w = NBTWriter()
	w.write_named_tag(10, '', root)
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, 'wb') as fh:
		with gzip.GzipFile(filename='', mode='wb', fileobj=fh, mtime=0) as gz:
			gz.write(w.buf.getvalue())


class Builder:
	"""A fixed box of blocks; a later put() at a position replaces an earlier one."""

	def __init__(self, size):
		self.size = size
		self.palette = []
		self.palette_idx = {}
		self.grid = {}

	def _state(self, name, props):
		key = (name, tuple(sorted((props or {}).items())))
		if key not in self.palette_idx:
			children = [(8, 'id', name)]
			if props:
				children.append((10, 'properties', [(8, k, str(v)) for k, v in sorted(props.items())]))
			self.palette_idx[key] = len(self.palette)
			self.palette.append(children)
		return self.palette_idx[key]

	def put(self, x, y, z, name, props=None, nbt=None):
		sx, sy, sz = self.size
		if not (0 <= x < sx and 0 <= y < sy and 0 <= z < sz):
			raise ValueError('%s at (%d,%d,%d) is outside the box' % (name, x, y, z))
		self.grid[(x, y, z)] = (name, props, nbt)

	def fill(self, x1, y1, z1, x2, y2, z2, name, props=None):
		for x in range(x1, x2 + 1):
			for y in range(y1, y2 + 1):
				for z in range(z1, z2 + 1):
					self.put(x, y, z, name, props)

	def counts(self):
		out = {}
		for name, _, _ in self.grid.values():
			if name != 'minecraft:air':
				out[name] = out.get(name, 0) + 1
		return out

	def save(self, path):
		sx, sy, sz = self.size
		# Air above the ground row, so the building clears whatever it lands in;
		# the ground row itself is left alone where nothing was put.
		for x in range(sx):
			for y in range(1, sy):
				for z in range(sz):
					self.grid.setdefault((x, y, z), ('minecraft:air', None, None))
		blocks = []
		for (x, y, z), (name, props, nbt) in sorted(self.grid.items()):
			children = [(9, 'pos', (3, [x, y, z])), (3, 'state', self._state(name, props))]
			if nbt:
				children.append((10, 'nbt', nbt))
			blocks.append(children)
		write_structure(path, self.size, self.palette, blocks)


# -- Per-biome materials -------------------------------------------------
# The same choices lets-cook's smokehouses and village-mail's post offices make,
# measured from each biome's vanilla houses: snowy and savanna villages have no
# cobblestone, desert ones no wood in their walls.

BIOMES = {
	'plains': dict(base='minecraft:cobblestone', deck='minecraft:oak_planks',
		wall='minecraft:oak_planks', post='minecraft:oak_log', stairs='minecraft:oak_stairs',
		slab='minecraft:oak_slab', window=True),
	'taiga': dict(base='minecraft:cobblestone', deck='minecraft:spruce_planks',
		wall='minecraft:spruce_planks', post='minecraft:spruce_log', stairs='minecraft:spruce_stairs',
		slab='minecraft:spruce_slab', window=True),
	'snowy': dict(base='minecraft:spruce_planks', deck='minecraft:spruce_planks',
		wall='minecraft:spruce_planks', post='minecraft:stripped_spruce_log', stairs='minecraft:spruce_stairs',
		slab='minecraft:spruce_slab', window=True),
	'savanna': dict(base='minecraft:terracotta', deck='minecraft:acacia_planks',
		wall='minecraft:acacia_planks', post='minecraft:acacia_log', stairs='minecraft:acacia_stairs',
		slab='minecraft:acacia_slab', window=True),
	'desert': dict(base='minecraft:sandstone', deck='minecraft:smooth_sandstone',
		wall='minecraft:sandstone', post='minecraft:cut_sandstone', stairs='minecraft:sandstone_stairs',
		slab='minecraft:sandstone_slab', window=False),
}

W, H, D = 11, 6, 6
LINE_Z = 0
BACK_Z = 4
BRAKE = (5, 1, LINE_Z)
LEVER = (5, 1, 1)
STONECUTTER = (5, 1, 3)
CHEST = (7, 1, 3)
BENCHES = (2, 3, 9)
POSTS = ((0, 1), (W - 1, 1), (0, BACK_Z), (W - 1, BACK_Z))


def stair(facing, half='bottom'):
	return {'facing': facing, 'half': half, 'shape': 'straight', 'waterlogged': 'false'}


def axis_of(name):
	return name.endswith('_log') or name.endswith('_stem')


def rail(shape='east_west'):
	return {'shape': shape, 'waterlogged': 'false'}


def build(biome, m):
	b = Builder((W, H, D))

	# y=0: ballast under the line, the platform deck behind it.
	for x in range(W):
		b.put(x, 0, LINE_Z, 'minecraft:gravel')
		for z in range(1, BACK_Z + 1):
			b.put(x, 0, z, m['deck'])

	# y=1: the line, straight along x and open at both ends; the brake in the middle.
	for x in range(W):
		b.put(x, 1, LINE_Z, 'minecraft:rail', rail())
	b.put(*BRAKE, COPPER_POWERED_RAIL, dict(rail(), powered='false'))
	b.put(*LEVER, 'minecraft:lever', {'face': 'floor', 'facing': 'north', 'powered': 'false'})

	# The posts carrying the canopy, and the back wall between the back two.
	for x, z in POSTS:
		b.fill(x, 1, z, x, 3, z, m['post'], {'axis': 'y'} if axis_of(m['post']) else None)
	for x in range(1, W - 1):
		b.put(x, 1, BACK_Z, m['base'])
		b.fill(x, 2, BACK_Z, x, 3, BACK_Z, m['wall'])
	for x in (3, 7):
		if m['window']:
			b.put(x, 2, BACK_Z, 'minecraft:glass_pane',
				{'east': 'true', 'west': 'true', 'north': 'false', 'south': 'false', 'waterlogged': 'false'})
		else:
			b.put(x, 2, BACK_Z, 'minecraft:air')

	# Against the back wall: benches facing the line, the mason's stonecutter, the stores.
	for x in BENCHES:
		b.put(x, 1, 3, m['stairs'], stair('north'))
	b.put(*STONECUTTER, 'minecraft:stonecutter', {'facing': 'south'})
	b.put(*CHEST, 'minecraft:chest', {'facing': 'south', 'type': 'single', 'waterlogged': 'false'},
		[(8, 'id', 'minecraft:chest'), (8, 'LootTable', LOOT)])

	canopy(b, m)

	path = os.path.join(OUT_DIR, 'station_%s.nbt' % biome)
	b.save(path)
	return b.counts()


def canopy(b, m):
	"""Beams along the front and back posts, eaves over the line and the back, a low ridge."""
	beam = {'axis': 'x'} if axis_of(m['post']) else None
	for x in range(W):
		b.put(x, 4, LINE_Z, m['stairs'], stair('north'))
		b.put(x, 4, 1, m['post'], beam)
		b.put(x, 4, 2, m['wall'])
		b.put(x, 4, 3, m['wall'])
		b.put(x, 4, BACK_Z, m['post'], beam)
		b.put(x, 4, BACK_Z + 1, m['stairs'], stair('south'))
		for z in range(1, BACK_Z + 1):
			b.put(x, 5, z, m['slab'], {'type': 'bottom', 'waterlogged': 'false'})
	# Hung from the front beam, over the platform's edge.
	for x in (2, W - 3):
		b.put(x, 3, 1, 'minecraft:lantern', {'hanging': 'true', 'waterlogged': 'false'})


if __name__ == '__main__':
	for biome, materials in BIOMES.items():
		counts = build(biome, materials)
		print('station_%s: %s' % (biome, ', '.join(
			'%s %d' % (k.split(':')[1], v) for k, v in sorted(counts.items(), key=lambda kv: -kv[1]))))
