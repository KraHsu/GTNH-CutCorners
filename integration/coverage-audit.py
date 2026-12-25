#!/usr/bin/env python3
"""Read-only call-chain audit of scanner TSVs and registered GT prototypes.

Static reachability is evidence of an injection path, not a functional test.
"""
import argparse,csv,json,collections
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--bytecode',type=Path,required=True);p.add_argument('--inventory',type=Path);p.add_argument('--out',type=Path,required=True);a=p.parse_args();a.out.mkdir(exist_ok=True,parents=True)
def read(name):
 with (a.bytecode/name).open() as f:return list(csv.DictReader(f,delimiter='\t'))
classes={r['class']:r for r in read('classes.tsv')};methods={(r['owner'],r['name'],r['desc']):r for r in read('methods.tsv')};calls=collections.defaultdict(list);writes=collections.defaultdict(list)
for r in read('calls.tsv'):calls[(r['owner'],r['method'],r['desc'])].append(r)
for r in read('writes.tsv'):writes[(r['owner'],r['method'],r['desc'])].append(r)
def chain(c):
 result=[]
 while c and c!='null' and c not in result:
  result.append(c);c=classes.get(c,{}).get('super')
 return result
def resolve(owner,name,desc):
 for c in chain(owner):
  if (c,name,desc) in methods:return (c,name,desc)
 return None
hooks={
 ('gregtech/api/metatileentity/implementations/MTEBasicMachine','onPostTick'):'shared-singleblock',
 ('gregtech/api/metatileentity/implementations/MTEMultiBlockBase','incrementProgressTime'):'shared-multiblock',
 ('gregtech/common/tileentities/machines/multi/MTEBrickedBlastFurnace','onPostTick'):'primitive-bricked-v3',
 ('gregtech/common/tileentities/machines/multi/MTECokeOven','checkRecipeProgress'):'primitive-coke-v3',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationPlant','updateCycleProgress'):'purification-cycle',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationUnitPlasmaHeater','runMachine'):'purification-phase',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationUnitDegasser','runMachine'):'purification-phase',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationUnitFlocculation','runMachine'):'purification-phase',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationUnitPhAdjustment','runMachine'):'purification-phase',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationUnitUVTreatment','runMachine'):'purification-phase',
 ('gregtech/common/tileentities/machines/multi/purification/MTEPurificationUnitBaryonicPerfection','runMachine'):'purification-phase',
 ('gregtech/common/tileentities/machines/multi/MTEFusionComputer','onPostTick'):'fusion-computer',
 ('goodgenerator/blocks/tileEntity/base/MTELargeFusionComputer','onPostTick'):'large-fusion-computer',
 ('gtnhlanth/common/tileentity/MTETargetChamber','incrementProgressTime'):'target-chamber',
 ('tectech/thing/metaTileEntity/multi/bec/MTEBECIONode','incrementProgressTime'):'bec-io-node',
 ('tectech/thing/metaTileEntity/multi/MTEResearchStation','onRunningTick'):'research-computation',
 ('gregtech/common/tileentities/machines/basic/MTEMiner','onPostTick'):'basic-miner',
 ('gregtech/common/misc/DrillingLogicDelegate','onPostTickRetract'):'miner-retract',
 ('gregtech/common/tileentities/machines/basic/MTEPump','onPostTick'):'basic-pump',
 ('gregtech/common/tileentities/machines/basic/MTEPump','consumeFluid'):'basic-pump-energy',
 ('net/minecraft/tileentity/TileEntityFurnace','func_145845_h'):'vanilla-furnace',
 ('net/minecraft/tileentity/TileEntityFurnace','updateEntity'):'vanilla-furnace',
 ('ganymedes01/etfuturum/tileentities/TileEntityBlastFurnace','func_145845_h'):'efr-furnace',
 ('ganymedes01/etfuturum/tileentities/TileEntityBlastFurnace','updateEntity'):'efr-furnace',
 ('ganymedes01/etfuturum/tileentities/TileEntitySmoker','func_145845_h'):'efr-furnace',
 ('ganymedes01/etfuturum/tileentities/TileEntitySmoker','updateEntity'):'efr-furnace',
 ('ic2/core/block/machine/tileentity/TileEntityStandardMachine','updateEntityServer'):'ic2-standard',
 ('ic2/core/block/machine/tileentity/TileEntityInduction','updateEntityServer'):'ic2-induction',
 ('crazypants/enderio/machine/AbstractPoweredTaskEntity','usePower'):'enderio-powered-task',
 ('forestry/core/tiles/TilePowered','updateServerSide'):'forestry-powered',
 ('forestry/factory/tiles/TileMoistener','updateServerSide'):'forestry-moistener',
 ('thaumcraft/common/tiles/TileAlchemyFurnace','canSmelt'):'thaumcraft-alchemy-furnace',
 ('thaumcraft/common/tiles/TileCentrifuge','func_145845_h'):'thaumcraft-centrifuge',
 ('thaumcraft/common/tiles/TileCentrifuge','updateEntity'):'thaumcraft-centrifuge',
 ('thaumcraft/common/tiles/TileInfusionMatrix','func_145845_h'):'thaumcraft-infusion',
 ('thaumcraft/common/tiles/TileInfusionMatrix','updateEntity'):'thaumcraft-infusion',
 ('mods/railcraft/common/blocks/machine/alpha/TileBlastFurnace','func_145845_h'):'railcraft-blast',
 ('mods/railcraft/common/blocks/machine/alpha/TileBlastFurnace','updateEntity'):'railcraft-blast',
 ('mods/railcraft/common/blocks/machine/alpha/TileCokeOven','func_145845_h'):'railcraft-coke',
 ('mods/railcraft/common/blocks/machine/alpha/TileCokeOven','updateEntity'):'railcraft-coke',
 ('mods/railcraft/common/blocks/machine/alpha/TileRockCrusher','func_145845_h'):'railcraft-rock-crusher',
 ('mods/railcraft/common/blocks/machine/alpha/TileRockCrusher','updateEntity'):'railcraft-rock-crusher',
 ('mods/railcraft/common/blocks/machine/alpha/TileRollingMachine','func_145845_h'):'railcraft-rolling',
 ('mods/railcraft/common/blocks/machine/alpha/TileRollingMachine','updateEntity'):'railcraft-rolling',
 ('mods/railcraft/common/blocks/machine/alpha/TileSteamOven','func_145845_h'):'railcraft-steam-oven',
 ('mods/railcraft/common/blocks/machine/alpha/TileSteamOven','updateEntity'):'railcraft-steam-oven',
 ('mods/railcraft/common/blocks/machine/alpha/TileSteamOven','drainSteam'):'railcraft-steam-oven',
}
rootdesc='(Lgregtech/api/interfaces/tileentity/IGregTechTileEntity;J)V'
def audit(c):
 ancestry=chain(c);family=set(ancestry);todo=[]
 for name,desc in [('onPreTick',rootdesc),('onPostTick',rootdesc),('func_145845_h','()V'),('updateEntity','()V'),('updateEntityServer','()V'),('updateServerSide','()V')]:
  found=resolve(c,name,desc)
  if found:todo.append(found)
 seen=set();paths={k:[k] for k in todo};foundhooks=[];advances=[]
 while todo:
  m=todo.pop()
  if m in seen:continue
  seen.add(m)
  if (m[0],m[1]) in hooks:foundhooks.append({'hook':hooks[(m[0],m[1])],'method':list(m),'path':[list(x) for x in paths[m]]})
  for w in writes.get(m,[]):
   if w['reads_same_field']!='true' or not any(op in w['arithmetic'] for op in ['96','97','98','99']):continue
   window=w['window'].split(' | ')
   if len(window)>1 and window[-2].split(' ')[0] in ['2','3','9','11','14']:continue
   if 'max' in w['field'].lower():continue
   advances.append({'owner':m[0],'method':m[1],'field':w['field'],'index':w['index'],'window':w['window'],'hooked_method':hooks.get((m[0],m[1])),'path':[list(x) for x in paths[m]]})
  for call in calls.get(m,[]):
   target=call['target'];opcode=int(call['opcode'])
   if target not in family:continue
   dispatch=c if opcode in (182,185) else target
   dest=resolve(dispatch,call['name'],call['target_desc'])
   if dest and dest not in seen:
    if dest not in paths:paths[dest]=paths[m]+[dest]
    todo.append(dest)
 return {'class':c.replace('/','.'),'jar':classes.get(c,{}).get('jar'),'ancestry':[x.replace('/','.') for x in ancestry],'reachable_methods':len(seen),'hooks':foundhooks,'candidate_counter_advances':advances,'has_progress_field':any('mProgresstime:' in classes.get(x,{}).get('fields','') for x in ancestry)}
if a.inventory:
 inv=json.loads(a.inventory.read_text());byclass=collections.defaultdict(list)
 for row in inv['machines']:byclass[row['class']].append(row)
 rows=[]
 for c,instances in sorted(byclass.items()):
  row=audit(c.replace('.','/'));row['instances']=instances;row['registered_count']=len(instances);rows.append(row)
else:
 rows=[audit(c) for c,r in classes.items() if r['selected']=='true' and int(r['access'])&0x0600==0]
(a.out/'call-chains.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2)+'\n')
summary={'classes':len(rows),'with_hooks':sum(bool(r['hooks']) for r in rows),'progress_without_hooks':[r['class'] for r in rows if r['has_progress_field'] and not r['hooks']]}
(a.out/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n');print(json.dumps(summary,ensure_ascii=False))
