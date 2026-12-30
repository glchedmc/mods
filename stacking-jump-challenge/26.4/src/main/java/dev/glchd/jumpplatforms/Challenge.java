package dev.glchd.jumpplatforms;
import dev.glchd.jumpplatforms.core.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import static dev.glchd.jumpplatforms.ChallengeMod.*;

public final class Challenge {

static DustParticleOptions dust(int color){return new DustParticleOptions(color&0xFFFFFF,1.2f);}
static void overlay(ServerPlayer p,String text){p.sendOverlayMessage(Component.literal(text));}
static String dimOf(Level l){return l.dimension().identifier().toString();}
static boolean boss(Entity e){
 String id=entityId(e);
 return id.equals("minecraft:ender_dragon")||id.equals("minecraft:wither")||id.equals("minecraft:elder_guardian")||id.equals("minecraft:warden");
}
static Entity findEntity(UUID id){
 if(server()==null)return null;
 return findLoaded(id);
}
static Entity findLoaded(UUID id){
 for(ServerLevel l:server().getAllLevels()){
  Entity e=l.getEntity(id);
  if(e!=null)return e;
 }
 return null;
}
static Vec3 flat(Vec3 from,Vec3 to){
 Vec3 d=new Vec3(to.x-from.x,0,to.z-from.z);
 return d.lengthSqr()<1e-6?new Vec3(1,0,0):d.normalize();
}

static final class S{boolean pending,tower,rescueUsed,wasSneak;Vec3 origin;double dx,dz;int age,count,made;long warned;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static Set<Block> building;
static boolean isBuilding(ItemStack stack){
 if(stack.isEmpty()||!(stack.getItem() instanceof BlockItem bi)||stack.isDamaged())return false;
 if(building==null)building=Set.of(Blocks.DIRT,Blocks.COARSE_DIRT,Blocks.COBBLESTONE,Blocks.COBBLED_DEEPSLATE,
   Blocks.STONE,Blocks.DEEPSLATE,Blocks.ANDESITE,Blocks.DIORITE,Blocks.GRANITE,Blocks.TUFF,
   Blocks.NETHERRACK,Blocks.END_STONE,Blocks.OAK_PLANKS,Blocks.SPRUCE_PLANKS,Blocks.BIRCH_PLANKS,
   Blocks.JUNGLE_PLANKS,Blocks.ACACIA_PLANKS,Blocks.DARK_OAK_PLANKS,Blocks.MANGROVE_PLANKS,Blocks.CHERRY_PLANKS);
 return building.contains(bi.getBlock());
}
static int blockSlot(ServerPlayer p){
 var inv=p.getInventory();int selected=inv.getSelectedSlot();
 if(isBuilding(inv.getItem(selected)))return selected;
 for(int i=35;i>=0;i--)if(isBuilding(inv.getItem(i)))return i;
 return -1;
}
static int payment(ServerPlayer p){
 if(p.isCreative())return -2;
 if(c().cost!=2){int slot=blockSlot(p);if(slot>=0)return slot;}
 if(c().cost==1)return -1;
 if(c().hungerCost<=0||p.getFoodData().getFoodLevel()>0)return -2;
 return -1;
}
static void pay(ServerPlayer p,int payment){
 if(p.isCreative())return;
 if(payment>=0){p.getInventory().getItem(payment).shrink(1);return;}
 double cost=Logic.hunger(c().hungerCost,intensity(p));
 int whole=(int)Math.floor(cost);
 var food=p.getFoodData();
 if(whole>0)food.setFoodLevel(Math.max(0,food.getFoodLevel()-whole));
 if(cost>whole)food.addExhaustion((float)((cost-whole)*4));
}
static int duration(ServerPlayer p){return Logic.duration(c().lifetime,intensity(p));}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();boolean sneak=p.isShiftKeyDown();
 if(p.isInWater()||p.isInLava()||p.onClimbable()||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying){
  s.pending=false;s.wasSneak=sneak;return;
 }
 if(p.onGround()){
  if(findChange(l,p.blockPosition().below())==null){s.count=0;s.rescueUsed=false;}
  s.pending=false;
 }
 if(t.jumped&&t.pos!=null&&!(c().sneakSkip&&sneak)){
  s.pending=true;s.origin=t.pos;s.age=0;
  double mx=p.getX()-t.pos.x,mz=p.getZ()-t.pos.z;
  double h=Math.sqrt(mx*mx+mz*mz);
  s.tower=h<.08;
  if(!s.tower){s.dx=mx/h;s.dz=mz/h;}
 }
 if(c().rescue&&sneak&&!s.wasSneak&&!p.onGround()&&!s.rescueUsed&&t.pos!=null&&p.getY()<t.pos.y-.15){
  s.rescueUsed=true;s.pending=true;s.tower=true;s.origin=new Vec3(p.getX(),Math.floor(p.getY()),p.getZ());s.age=0;
  // A rescue platform appears below the descending player.
  BlockPos rescue=BlockPos.containing(p.getX(),Math.floor(p.getY()-.05)-1,p.getZ());
  if(create(p,rescue,s,true)){s.pending=false;p.resetFallDistance();effect(p,MobEffects.SLOW_FALLING,20,0);}
 }
 s.wasSneak=sneak;
 if(s.pending){
  s.age++;
  BlockPos base;
  boolean ready=true;
  if(s.tower){
   base=BlockPos.containing(s.origin.x,s.origin.y+.01,s.origin.z);
   ready=p.getY()>=base.getY()+1.0;
  }else{
   base=BlockPos.containing(s.origin.x+s.dx*1.7,s.origin.y+.01,s.origin.z+s.dz*1.7).below();
   if(l.isLoaded(base)&&!l.getBlockState(base).isAir()){
    // Jumping toward existing ground creates a raised step, placed after the player rises.
    base=base.above();
    ready=p.getY()>=base.getY()+.85;
   }
  }
  if(ready){
   if(create(p,base,s,false))s.pending=false;
  }
  if(s.age>16)s.pending=false;
 }
 if(c().ticks%5==0){
  Iterator<Config.Change> it=c().changes.iterator();
  int warnings=0;
  while(it.hasNext()){
   Config.Change ch=it.next();
   if(!ch.dim.equals(dimOf(l)))continue;
   BlockPos pos=BlockPos.of(ch.pos);
   if(pos.distSqr(p.blockPosition())>100)continue;
   long left=ch.expires-c().ticks;
   if(left<=20&&left>0){
    if(warnings++<12)particles(l,dust(c().warningColor),pos.getX()+.5,pos.getY()+1.05,pos.getZ()+.5,2,.3);
    if(c().softEnding){
     AABB area=new AABB(pos.getX()-.1,pos.getY()+.9,pos.getZ()-.1,pos.getX()+1.1,pos.getY()+1.4,pos.getZ()+1.1);
     if(area.intersects(p.getBoundingBox()))effect(p,MobEffects.SLOW_FALLING,60,0);
    }
   }
  }
 }
}
static boolean create(ServerPlayer p,BlockPos base,S s,boolean rescue){
 ServerLevel l=p.level();
 if(s.count>=c().maxAirPlatforms){
  if(c().ticks>=s.warned){overlay(p,"Platform limit reached. Touch solid ground to recharge.");s.warned=c().ticks+40;}
  return true;
 }
 List<BlockPos> cells=new ArrayList<>();cells.add(base);
 if(c().size==2){
  for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0)cells.add(base.offset(x,0,z));
 }else if(c().size==1){
  Direction dir=Direction.fromYRot(p.getYRot());
  cells.add(base.relative(dir));cells.add(base.relative(dir.getOpposite()));
 }
 List<BlockPos> free=new ArrayList<>();
 for(BlockPos q:cells){
  if(!l.isLoaded(q)||l.isOutsideBuildHeight(q)||findChange(l,q)!=null)continue;
  BlockState old=l.getBlockState(q);
  if(!old.isAir()||!old.getFluidState().isEmpty())continue;
  AABB box=new AABB(q);
  if(!l.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive()).isEmpty())continue;
  free.add(q.immutable());
 }
 if(free.isEmpty()||!free.contains(base))return false;
 int pay=payment(p);
 if(pay==-1){
  if(c().ticks>=s.warned){overlay(p,"No platform: you need building blocks or food.");s.warned=c().ticks+40;}
  return true;
 }
 int ticks=duration(p),placed=0;
 BlockState platform=Blocks.GLASS.defaultBlockState();
 for(BlockPos q:free){
  if(c().changes.size()>=1200)break;
  BlockState old=l.getBlockState(q);
  Config.Change ch=new Config.Change();ch.dim=dimOf(l);ch.pos=q.asLong();
  ch.original=blockId(old);ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();
  ch.originalState=old;ch.replacement=blockId(platform);ch.expires=c().ticks+ticks;
  if(l.setBlock(q,platform,3)){
   c().changes.add(ch);placed++;
   particles(l,dust(c().effectColor),q.getX()+.5,q.getY()+1.02,q.getZ()+.5,6,.35);
  }
 }
 if(placed==0)return false;
 pay(p,pay);s.count++;s.made++;
 sound(l,Vec3.atCenterOf(base),SoundEvents.AMETHYST_BLOCK_CHIME,rescue?1.6f:1.1f);
 return true;
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);int blocks=0;
 for(int i=0;i<36;i++){ItemStack item=p.getInventory().getItem(i);if(isBuilding(item))blocks+=item.getCount();}
 int pay=payment(p);
 String cost=p.isCreative()?"Free in creative":pay>=0?"One building block":pay==-2?fmt(Logic.hunger(c().hungerCost,intensity(p)))+" hunger":"Unavailable";
 return List.of("Jump platforms: "+s.count+"/"+c().maxAirPlatforms,
  "Next platform cost: "+cost,"Building blocks: "+blocks);
}

public static void init(){

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(level instanceof ServerLevel l&&findChange(l,pos)!=null){
   if(player instanceof ServerPlayer p)overlay(p,"Temporary jump platforms disappear on their own.");
   return false;
  }
  return true;
 });

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
