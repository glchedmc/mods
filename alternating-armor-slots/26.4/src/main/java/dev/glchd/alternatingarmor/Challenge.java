package dev.glchd.alternatingarmor;
import dev.glchd.alternatingarmor.core.*;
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
import static dev.glchd.alternatingarmor.ChallengeMod.*;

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

static final EquipmentSlot[] SLOTS={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
static final String[] NAMES={"Helmet","Chestplate","Leggings","Boots"};
static final Map<UUID,ServerPlayer> players=new HashMap<>();
static final Map<UUID,Integer> previous=new HashMap<>();
static long cycle(ServerPlayer p){return Logic.cycle(c().slotSeconds,intensity(p));}
static int current(ServerPlayer p){return Logic.slot(c().ticks/cycle(p),c().order);}
static boolean enabled(ServerPlayer p,int i){
 int cur=current(p);return i==cur||(c().activeSlots==1&&i==(cur+(c().order==0?1:3))%4);
}
static double[] armor(ItemStack item,EquipmentSlot slot){
 double[] out=new double[2];
 if(!item.isEmpty())item.forEachModifier(slot,(attr,mod)->{
  if(mod.operation()!=ADD)return;
  if(attr.equals(Attributes.ARMOR))out[0]+=mod.amount();
  if(attr.equals(Attributes.ARMOR_TOUGHNESS))out[1]+=mod.amount();
 });
 return out;
}
static void apply(ServerPlayer p){
 double[] wanted=new double[2];boolean wearing=false;
 for(int i=0;i<4;i++){
  if(enabled(p,i)){if(!p.getItemBySlot(SLOTS[i]).isEmpty())wearing=true;continue;}
  double[] a=armor(p.getItemBySlot(SLOTS[i]),SLOTS[i]);
  double remove=1-c().inactiveProtection/100.0;
  wanted[0]+=a[0]*remove;wanted[1]+=a[1]*remove;
 }
 modifier(p,Attributes.ARMOR,"inactive",-wanted[0],ADD);
 modifier(p,Attributes.ARMOR_TOUGHNESS,"inactive",-wanted[1],ADD);
 speed(p,c().bonusForWearing&&wearing?.15:0);
}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(e instanceof ServerPlayer p&&active(p)){players.put(p.getUUID(),p);apply(p);}
 return true;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 players.put(p.getUUID(),p);apply(p);
 int cur=current(p);Integer old=previous.put(p.getUUID(),cur);
 if(old!=null&&old!=cur){
  sound(p.level(),p.position(),SoundEvents.ARMOR_EQUIP_IRON.value(),1.2f);
  overlay(p,"Active armor: "+NAMES[cur]+(c().activeSlots==1?" + "+NAMES[(cur+(c().order==0?1:3))%4]:""));
 }
 if(c().ticks%10==0){
  double h=switch(cur){case 0->1.8;case 1->1.3;case 2->.7;default->.15;};
  ring(p.level(),p.position().add(0,h,0),.45,dust(c().effectColor));
 }
}
static void cleanup(UUID id){
 ServerPlayer p=players.remove(id);previous.remove(id);
 if(p!=null){removeModifier(p,Attributes.ARMOR,"inactive");removeModifier(p,Attributes.ARMOR_TOUGHNESS,"inactive");clearSpeed(p);}
}
public static void leave(UUID id){cleanup(id);}
public static void inactive(ServerPlayer p){players.put(p.getUUID(),p);cleanup(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(players.keySet()))cleanup(id);players.clear();previous.clear();}
public static List<String> hud(ServerPlayer p){
 int cur=current(p);StringBuilder b=new StringBuilder();
 for(int i=0;i<4;i++){
  if(i>0)b.append(" | ");
  String n=NAMES[i];
  b.append(enabled(p,i)?"*"+n+"*":n);
 }
 long len=cycle(p);
 StringBuilder h=new StringBuilder("Active: "+NAMES[cur]);
 if(c().activeSlots==1)h.append(" + ").append(NAMES[(cur+(c().order==0?1:3))%4]);
 return List.of(h.toString(),"Next armor change: "+time(len-c().ticks%len),b.toString());
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
