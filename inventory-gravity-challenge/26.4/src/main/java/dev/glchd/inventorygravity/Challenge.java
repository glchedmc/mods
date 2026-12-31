package dev.glchd.inventorygravity;
import dev.glchd.inventorygravity.core.*;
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
import static dev.glchd.inventorygravity.ChallengeMod.*;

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

static final class S{long next;int direction,shifts;boolean warned;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->{S s=new S();s.next=c().ticks+Logic.interval(c().shiftSeconds,intensity(p));return s;});}
static boolean locked(ServerPlayer p,int slot){
 ItemStack item=p.getInventory().getItem(slot);
 return Logic.locked(slot,c().favoriteSlots,c().lockSelected?p.getInventory().getSelectedSlot():-1)
   ||(c().lockRenamed&&!item.isEmpty()&&item.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME));
}
static boolean paused(ServerPlayer p){return c().pauseContainers&&p.containerMenu!=p.inventoryMenu;}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks;var inv=p.getInventory();
 if(paused(p)){s.next++;return;}
 if(!s.warned&&s.next-now<=40){
  s.warned=true;
  overlay(p,"Inventory shifting "+(s.direction==0?"from hotbar to storage":"from storage to hotbar")+" soon");
  sound(p.level(),p.position(),SoundEvents.NOTE_BLOCK_PLING.value(),1.1f);
 }
 if(now<s.next)return;
 int dir=c().direction==0?s.direction:c().direction-1;
 int moved=0;
 Set<Integer> touched=new HashSet<>();
 for(int n=0;n<c().itemsPerShift;n++){
  List<Integer> source=new ArrayList<>();
  int start=dir==0?0:9,end=dir==0?9:36;
  for(int i=start;i<end;i++)if(!touched.contains(i)&&!locked(p,i)&&!inv.getItem(i).isEmpty())source.add(i);
  if(source.isEmpty())break;
  int from=source.get(p.getRandom().nextInt(source.size()));
  List<Integer> dest=new ArrayList<>(),empty=new ArrayList<>();
  int ds=dir==0?9:0,de=dir==0?36:9;
  for(int i=ds;i<de;i++)if(!touched.contains(i)&&!locked(p,i)){
   dest.add(i);if(inv.getItem(i).isEmpty())empty.add(i);
  }
  if(dest.isEmpty())break;
  // Swapping with a non-empty destination also redistributes items in both directions.
  List<Integer> choices=dir==1&&!empty.isEmpty()?empty:dest;
  int to=choices.get(p.getRandom().nextInt(choices.size()));
  ItemStack a=inv.getItem(from),b=inv.getItem(to);
  inv.setItem(to,a);inv.setItem(from,b);
  touched.add(from);touched.add(to);moved++;
 }
 if(moved>0){
  inv.setChanged();p.containerMenu.broadcastChanges();p.inventoryMenu.broadcastChanges();
  s.shifts++;
  particles(p.level(),dust(c().effectColor),p.getX(),p.getY()+1,p.getZ(),15,.4);
  sound(p.level(),p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1);
 }
 s.direction=1-s.direction;s.warned=false;s.next=now+Logic.interval(c().shiftSeconds,intensity(p));
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);int dir=c().direction==0?s.direction:c().direction-1;
 return List.of("Inventory shift: "+(paused(p)?"paused in container":time(s.next-c().ticks)),
 dir==0?"Next: hotbar to storage":"Next: storage to hotbar",
 "Locked hotbar slots: "+(c().favoriteSlots==0?"none":"1-"+c().favoriteSlots)+(c().lockSelected?" + selected":""));
}

public static void init(){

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
