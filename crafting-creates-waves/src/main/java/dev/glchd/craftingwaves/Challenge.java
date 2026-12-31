package dev.glchd.craftingwaves;
import dev.glchd.craftingwaves.core.*;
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
import static dev.glchd.craftingwaves.ChallengeMod.*;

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

static final AttributeModifier.Operation MUL=AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
static final AttributeModifier.Operation ADD=AttributeModifier.Operation.ADD_VALUE;
static void speed(LivingEntity e,double amount){modifier(e,Attributes.MOVEMENT_SPEED,"speed",amount,MUL);}
static void clearSpeed(LivingEntity e){removeModifier(e,Attributes.MOVEMENT_SPEED,"speed");}
static boolean ordinary(Entity e){return e instanceof Mob m&&m.isAlive()&&!m.isRemoved()&&m instanceof Enemy&&!boss(m);}
static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
static void burst(ServerLevel l,Vec3 v,int color,int n){particles(l,dust(color),v.x,v.y,v.z,n,.35);}
static Vec3 center(Entity e){return e.position().add(0,e.getBbHeight()*.5,0);}
static boolean loaded(ServerLevel l,BlockPos p){return !l.isOutsideBuildHeight(p)&&l.isLoaded(p);}
static boolean passable(ServerLevel l,BlockPos p){
 if(!loaded(l,p))return false;
 BlockState b=l.getBlockState(p);
 return b.getCollisionShape(l,p).isEmpty()&&b.getFluidState().isEmpty();
}
static boolean solid(ServerLevel l,BlockPos p){
 if(!loaded(l,p))return false;
 BlockState b=l.getBlockState(p);
 return !b.getCollisionShape(l,p).isEmpty()&&b.getFluidState().isEmpty();
}
static boolean safeSpot(ServerLevel l,Entity e,Vec3 pos){
 BlockPos f=BlockPos.containing(pos.x,pos.y+.01,pos.z);
 if(!loaded(l,f)||!solid(l,f.below()))return false;
 BlockState ground=l.getBlockState(f.below());
 if(ground.getBlock()==Blocks.MAGMA_BLOCK||ground.getBlock()==Blocks.CACTUS)return false;
 AABB box=e.getBoundingBox().move(pos.x-e.getX(),pos.y-e.getY(),pos.z-e.getZ());
 for(int x=(int)Math.floor(box.minX);x<=(int)Math.floor(box.maxX);x++)
  for(int z=(int)Math.floor(box.minZ);z<=(int)Math.floor(box.maxZ);z++)
   for(int y=(int)Math.floor(box.minY);y<=(int)Math.floor(box.maxY);y++){
    BlockPos q=new BlockPos(x,y,z);
    if(!loaded(l,q)||!l.getBlockState(q).getFluidState().isEmpty())return false;
    if(l.getBlockState(q).getBlock()==Blocks.FIRE||l.getBlockState(q).getBlock()==Blocks.COBWEB)return false;
   }
 return l.noCollision(e,box);
}
static boolean placeAir(ServerLevel l,BlockPos p,BlockState replacement,int ticks){
 if(c().changes.size()>=1200||!loaded(l,p)||findChange(l,p)!=null)return false;
 BlockState old=l.getBlockState(p);
 if(!old.isAir()||!replacement.canSurvive(l,p))return false;
 for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,new AABB(p),LivingEntity::isAlive))return false;
 Config.Change ch=new Config.Change();ch.dim=dimOf(l);ch.pos=p.asLong();
 ch.original=blockId(old);ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();
 ch.originalState=old;ch.replacement=blockId(replacement);ch.expires=c().ticks+ticks;
 if(!l.setBlock(p,replacement,3))return false;
 c().changes.add(ch);return true;
}
static double saved(ServerPlayer p,String key,double def){
 return c().savedData.getOrDefault(p.getUUID()+":"+key,def);
}
static void storeSaved(ServerPlayer p,String key,double value){c().savedData.put(p.getUUID()+":"+key,value);}

static final class S{
 Map<Item,Integer> counts=new HashMap<>();
 Map<String,Integer> ingredients=new HashMap<>();
 long ready;double pendingEnergy;int pendingKind;String pendingItem="";
}
static final Map<UUID,S> states=new HashMap<>();
static boolean initialized(S s){return s.ready!=Long.MIN_VALUE;}
static Map<Item,Integer> counts(ServerPlayer p){
 Map<Item,Integer> out=new HashMap<>();
 var stats=p.getStats();
 for(var stat:net.minecraft.stats.Stats.ITEM_CRAFTED){
  int n=stats.getValue(stat);if(n>0)out.put(stat.getValue(),n);
 }
 return out;
}
static Map<String,Integer> ingredients(ServerPlayer p){
 Map<String,Integer> out=new HashMap<>();
 if(p.containerMenu instanceof net.minecraft.world.inventory.AbstractCraftingMenu menu){
  for(var slot:menu.getInputGridSlots()){
   ItemStack item=slot.getItem();if(item.isEmpty())continue;
   out.merge(BuiltInRegistries.ITEM.getKey(item.getItem()).toString(),1,Integer::sum);
  }
 }
 return out;
}
static S st(ServerPlayer p){
 S s=states.get(p.getUUID());
 if(s==null){s=new S();s.counts=counts(p);s.ingredients=ingredients(p);states.put(p.getUUID(),s);}
 return s;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks;
 Map<String,Integer> grid=ingredients(p);
 boolean checkNow=now%5==0||!grid.equals(s.ingredients)||p.containerMenu instanceof net.minecraft.world.inventory.AbstractCraftingMenu&&now%2==0;
 if(checkNow){
  Map<Item,Integer> current=counts(p);
  for(var e:current.entrySet()){
   int delta=e.getValue()-s.counts.getOrDefault(e.getKey(),0);
   if(delta<=0)continue;
   String id=BuiltInRegistries.ITEM.getKey(e.getKey()).toString();
   double energy=0;
   for(var ing:s.ingredients.entrySet())energy+=Logic.material(ing.getKey())*ing.getValue();
   if(energy<=0)energy=Logic.material(id)*2;
   int kind=Logic.kind(id);
   s.pendingEnergy+=Logic.energy(energy,delta,intensity(p));
   if(kind!=0||s.pendingKind==0)s.pendingKind=kind;
   s.pendingItem=id;
  }
  s.counts=current;
 }
 s.ingredients=grid;
 if(s.pendingEnergy>0){
  if(now>=s.ready){
   wave(p,s);s.ready=now+c().cooldown*20L;
  }else if(!c().combineCrafts){
   // Discarding is avoided: even when combining is off, pending crafting waits for cooldown.
  }
 }
 if(now%10==0&&c().ticks<saved(p,"bonusUntil",0)){
  // The active bonus is shown by vanilla effects and the HUD.
 }
}
static void wave(ServerPlayer p,S s){
 ServerLevel l=p.level();double energy=s.pendingEnergy;int kind=s.pendingKind;
 s.pendingEnergy=0;s.pendingKind=0;
 storeSaved(p,"waves",saved(p,"waves",0)+1);
 int color=kind==0?0xFF8055:c().effectColor;
 for(int i=1;i<=3;i++)ring(l,p.position(),i*1.4,dust(color));
 sound(l,p.position(),kind==0?SoundEvents.WARDEN_HEARTBEAT:SoundEvents.AMETHYST_BLOCK_CHIME,kind==0?1.2f:1.5f);
 int duration=(int)Math.round(c().bonusSeconds*20*Math.min(2,1+energy/80));
 String benefit;
 switch(kind){
  case 1 -> {effect(p,MobEffects.HASTE,duration,0);benefit="Haste";}
  case 2 -> {effect(p,MobEffects.RESISTANCE,duration,0);benefit="Resistance";}
  case 3 -> {effect(p,MobEffects.STRENGTH,duration,0);benefit="Strength";}
  case 4 -> {effect(p,MobEffects.SPEED,duration,0);benefit="Speed";}
  case 5 -> {p.getFoodData().addExhaustion(-1);effect(p,MobEffects.REGENERATION,Math.min(duration,100),0);benefit="Regeneration";}
  default -> benefit="No bonus";
 }
 double noise=saved(p,"noise",0)+Logic.noise(energy,kind);
 int attracted=0;
 if(noise>=c().attractThreshold){
  double radius=Math.min(48,c().waveRadius*Math.min(1.5,.75+noise/40));
  for(Mob m:mobs(l,p.position(),radius))if(!boss(m)){
   m.setTarget(p);m.getNavigation().moveTo(p,1.1);
   line(l,center(m),center(p),dust(0xFF8055));attracted++;
  }
  noise=0;
 }
 storeSaved(p,"noise",noise);
 overlay(p,"Crafting wave: "+benefit+(attracted>0?" - attracted "+attracted+" hostile mobs":""));
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(killed instanceof Enemy)storeSaved(p,"noise",Math.max(0,saved(p,"noise",0)-4));
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static void reset(){clear();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 double n=saved(p,"noise",0);
 return List.of("Crafting noise "+fmt(n)+"/"+c().attractThreshold+" "+bar(n,c().attractThreshold),
 "Tools: haste | Armor: resistance | Weapons: strength","Crafting waves: "+Math.round(saved(p,"waves",0)));
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
