// node tools/export-drone-item.mjs — 导出 Java 1.21.1 静态物品模型和飞行、物品共用的贴图。
import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const assets = path.join(root, 'src/main/resources/assets/buildswarm');
const texture = 'buildswarm:item/swarm_drone';
const pose = (rotation, translation, size) => ({ rotation, translation, scale: [size, size, size] });
const display = {
  // 模型正面朝 -Z，背包从 +Z 看，展示框从 -Z 看。
  gui: pose([37, 166, 0], [0, -0.7, 0], 0.41),
  fixed: pose([-37, -14, 0], [0, -1, -8], 0.56),
  ground: pose([0, 0, 0], [0, 2, 0], 0.28),
  // Java 在左手视角会自动镜像偏航、滚转和横向平移。
  firstperson_righthand: pose([0, 145, 0], [-0.75, 2.5, -4], 0.25),
  firstperson_lefthand: pose([0, 145, 0], [-0.75, 2.5, -4], 0.25),
  thirdperson_righthand: pose([72, 0, 0], [0, 3.5, 0], 0.25),
  thirdperson_lefthand: pose([72, 0, 0], [0, 3.5, 0], 0.25),
  head: pose([0, 0, 0], [0, 11, 0], 0.4),
};

// 机身中心 (0,10,0) 对齐物品中心 (8,8,8)，旋转轴心也要作相同平移。
const center = ([x, y, z]) => [x + 8, y - 2, z + 8].map(n => +n.toFixed(6));

function itemCube(cube, { width, height }) {
  const { name, type, inflate, rotation = [0, 0, 0] } = cube;
  const [rx, ry, rz] = rotation;
  if (type !== 'cube' || inflate || rx || rz || ![0, 22.5, -22.5, 45, -45].includes(ry)) {
    throw new Error(`${name} 无法按当前姿态导出为 Java 物品方块`);
  }
  const from = center(cube.from), to = center(cube.to);
  if ([...from, ...to].some(n => !Number.isFinite(n) || n < -16 || n > 32)) {
    throw new Error(`${name} 超出 Java 物品坐标范围`);
  }
  const faces = {};
  for (const [direction, face] of Object.entries(cube.faces)) {
    if (face.texture === null) continue;
    // 保留盒 UV 的端点顺序，包括顶面和底面的翻转。
    const uv = face.uv.map((n, i) => +(n * 16 / (i % 2 ? height : width)).toFixed(6));
    if (uv.length !== 4 || uv.some(n => !Number.isFinite(n) || n < 0 || n > 16)) {
      throw new Error(`${name} 的 ${direction} 面 UV 越界`);
    }
    faces[direction] = { uv, texture: '#drone' };
    if (face.rotation) faces[direction].rotation = face.rotation;
  }
  const element = { name, from, to, faces };
  if (ry) element.rotation = { origin: center(cube.origin), axis: 'y', angle: ry };
  return element;
}

export function exportDroneItem(
  source = path.join(root, 'swarm_drone.bbmodel'),
  destination = assets,
) {
  const model = JSON.parse(fs.readFileSync(source, 'utf8'));
  if (model.textures.length !== 1 || model.groups.some(group => group.rotation?.some(Boolean))) {
    throw new Error('无人机物品导出需要单张图集和无旋转的初始骨骼');
  }
  const bitmap = model.textures[0].source;
  if (!bitmap?.startsWith('data:image/png;base64,')) throw new Error('请在 Blockbench 中将无人机 PNG 嵌入项目');
  const png = Buffer.from(bitmap.split(',')[1], 'base64');
  if (png.readUInt32BE(16) !== model.resolution.width || png.readUInt32BE(20) !== model.resolution.height) {
    throw new Error('无人机贴图尺寸与模型 UV 尺寸不符');
  }
  const elements = model.elements.filter(c => c.export !== false).map(c => itemCube(c, model.resolution));
  const item = { textures: { drone: texture, particle: '#drone' }, elements, display };
  const target = path.join(destination, 'models/item/swarm_drone.json');
  const image = path.join(destination, 'textures/item/swarm_drone.png');
  fs.mkdirSync(path.dirname(target), { recursive: true });
  fs.mkdirSync(path.dirname(image), { recursive: true });
  fs.writeFileSync(image, png);
  fs.writeFileSync(target, JSON.stringify(item, null, 2) + '\n');
  console.log(`swarm_drone: ${elements.length} cubes → ${target}`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === import.meta.filename) exportDroneItem();
