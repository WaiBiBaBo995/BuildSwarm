import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { exportDroneItem } from './export-drone-item.mjs';
const root=path.resolve(import.meta.dirname,'../src/main/resources');
const write=(name,data)=>{const p=path.join(root,name);fs.mkdirSync(path.dirname(p),{recursive:true});fs.writeFileSync(p,data);};
const json=(name,data)=>write(name,JSON.stringify(data,null,2)+'\n');
function crc(data){let c=0xffffffff;for(const byte of data){c^=byte;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}return(c^0xffffffff)>>>0;}
function png(name,color){const chunk=(type,data)=>{const t=Buffer.from(type),b=Buffer.alloc(4);b.writeUInt32BE(data.length);const check=Buffer.alloc(4);check.writeUInt32BE(crc(Buffer.concat([t,data])));return Buffer.concat([b,t,data,check]);};const ihdr=Buffer.alloc(13);ihdr.writeUInt32BE(16,0);ihdr.writeUInt32BE(16,4);ihdr[8]=8;ihdr[9]=6;const pixels=Buffer.alloc(16*(16*4+1));for(let y=0;y<16;y++)for(let x=0;x<16;x++){const n=y*65+1+x*4,shade=(x===0||y===0)?12:((x+y*3)%11===0?-7:0);for(let c=0;c<3;c++)pixels[n+c]=Math.max(0,Math.min(255,color[c]+shade));pixels[n+3]=255;}write(`assets/buildswarm/textures/item/${name}.png`,Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',ihdr),chunk('IDAT',zlib.deflateSync(pixels)),chunk('IEND',Buffer.alloc(0))]));}
if (!process.argv.includes('--examples-only')) {
  png('carbon',[28,29,35]);png('ceramic',[230,230,222]);png('orange',[246,144,42]);png('emitter',[255,211,132]);
  // 两种模式由根目录的 constructor_ray*.bbmodel 维护，保留共享外壳、呼吸灯贴图及原模型中的拆除模式 overrides。
  exportDroneItem();
  json('data/buildswarm/recipe/constructor_ray.json',{type:'minecraft:crafting_shaped',category:'equipment',pattern:['ICI','RGR','ICI'],key:{I:{item:'minecraft:iron_ingot'},C:{item:'minecraft:copper_ingot'},R:{item:'minecraft:redstone'},G:{item:'minecraft:glass'}},result:{id:'buildswarm:constructor_ray',count:1}});
  json('data/buildswarm/recipe/swarm_drone.json',{type:'minecraft:crafting_shapeless',category:'misc',ingredients:[{item:'minecraft:iron_ingot'},{item:'minecraft:iron_ingot'},{item:'minecraft:copper_ingot'},{item:'minecraft:redstone'}],result:{id:'buildswarm:swarm_drone',count:4}});
}
const u16=n=>{const b=Buffer.alloc(2);b.writeUInt16BE(n);return b;},i32=n=>{const b=Buffer.alloc(4);b.writeInt32BE(n);return b;},str=s=>{const b=Buffer.from(s);return Buffer.concat([u16(b.length),b]);};
const nbt=(type,name,payload)=>Buffer.concat([Buffer.from([type]),str(name),payload]);
const compound=tags=>Buffer.concat([...tags,Buffer.from([0])]);
const list=(type,values)=>Buffer.concat([Buffer.from([type]),i32(values.length),...values]);
write('data/buildswarm/structure/empty.nbt',zlib.gzipSync(nbt(10,'',compound([nbt(3,'DataVersion',i32(3955)),nbt(9,'size',list(3,[i32(16),i32(16),i32(16)])),nbt(9,'palette',list(10,[compound([nbt(8,'Name',str('minecraft:air'))])])),nbt(9,'blocks',list(10,[])),nbt(9,'entities',list(10,[]))]))));
function structure(name, cells, costs, category) {
  const palette = [...new Set(cells.map(c => c[3]))];
  const blocks = cells.map(([x, y, z, state]) => compound([
    nbt(9, 'pos', list(3, [i32(x), i32(y), i32(z)])),
    nbt(3, 'state', i32(palette.indexOf(state))),
  ]));
  const size = [0, 1, 2].map(axis => Math.max(...cells.map(c => c[axis])) + 1);
  const data = nbt(10, '', compound([
    nbt(3, 'DataVersion', i32(3955)),
    nbt(9, 'size', list(3, size.map(i32))),
    nbt(9, 'palette', list(10, palette.map(s => compound([nbt(8, 'Name', str(s))])))),
    nbt(9, 'blocks', list(10, blocks)),
    nbt(9, 'entities', list(10, [])),
  ]));
  write(`data/buildswarm/buildswarm/structures/${name}.nbt`, zlib.gzipSync(data, {mtime: 0}));
  json(`data/buildswarm/recipe/${name}.json`, {
    type: 'buildswarm:structure', category,
    materials: costs.map(([item, count, components]) => components ? {item, count, components} : {item, count}),
  });
  console.log(`${name}: ${cells.length} blocks`);
}

const platform = [];
for (let x = 0; x < 5; x++)
  for (let z = 0; z < 5; z++) platform.push([x, 0, z, 'minecraft:stone_bricks']);
structure('platform', platform, [['minecraft:cobblestone', 25]], 'buildings');

const calibration = [
  [0,0,0,'minecraft:smooth_stone'], [1,0,0,'minecraft:smooth_stone'],
  [0,1,0,'minecraft:light_gray_concrete'], [1,1,0,'minecraft:orange_concrete'],
  [1,2,0,'minecraft:glass'],
];
structure('calibration_station', calibration, [
  ['minecraft:iron_ingot',4],
  ['minecraft:paper',1,{'minecraft:custom_name':JSON.stringify('Calibration Card')}],
], 'workstations');

// Each source is enclosed at its own elevation. The lower ledges are outside the retaining wall.
const basin = [];
const blocks = {
  S: 'minecraft:smooth_quartz_slab', D: 'minecraft:dark_prismarine', P: 'minecraft:prismarine_bricks',
  L: 'minecraft:sea_lantern', Q: 'minecraft:smooth_quartz', W: 'minecraft:water',
};
const layers = [
  ['  SSS  ', ' DDDDD ', 'SDPPPDS', 'SDPLPDS', 'SDPPPDS', ' DDDDD ', '  SSS  '],
  ['       ', ' LQQQL ', ' QWWWQ ', ' QWWWQ ', ' QWWWQ ', ' LQQQL ', '       '],
];
layers.forEach((rows, y) => rows.forEach((line, z) => [...line].forEach((key, x) => {
  if (key !== ' ') basin.push([x, y, z, blocks[key]]);
})));
structure('water_basin', basin, [
  [blocks.D, 16], [blocks.P, 8], [blocks.Q, 12], [blocks.S, 12], [blocks.L, 5],
  ['minecraft:water_bucket', 2],
], 'workstations');

json('data/buildswarm/buildswarm/categories/buildings.json', {
  order: 0,
  structures: ['buildswarm:platform'],
});
json('data/buildswarm/buildswarm/categories/workstations.json', {
  order: 10,
  structures: ['buildswarm:calibration_station', 'buildswarm:water_basin'],
});
