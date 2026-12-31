package dev.glchd.healthground;
import dev.glchd.healthground.core.*;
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
import static dev.glchd.healthground.ChallengeMod.*;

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

static final class S{ServerPlayer p;int previous=-1;long lastBurst=-1000;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){S s=states.computeIfAbsent(p.getUUID(),k->new S());s.p=p;return s;}
static int stage(ServerPlayer p){return Logic.stage(p.getHealth()/Math.max(1,p.getMaxHealth()),c().fullHealth/100.0,c().lowHealth/100.0);}
static String name(int s){return switch(s){case 0->"Healthy moss";case 1->"Uneven packed mud";default->"Cracked dark ground";};}
static int color(int s){return switch(s){case 0->c().effectColor;case 1->0xFFCF55;default->0xFF5555;};}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;int stage=stage(p);
 if(stage!=s.previous){
  if(s.previous>=0){
   // Remove this player's nearby older ground so the new health state is immediately visible.
   Iterator<Config.Change> it=c().changes.iterator();
   while(it.hasNext()){
    Config.Change ch=it.next();
    if(ch.dim.equals(dimOf(l))&&BlockPos.of(ch.pos).distSqr(p.blockPosition())<=64)ch.expires=Math.min(ch.expires,now);
   }
   sound(l,p.position(),SoundEvents.GRASS.placeSound().map(h -> h.value()).orElse(SoundEvents.BONE_MEAL_USE),stage==0?1.4f:stage==1?1f:.6f);
  }
  if(stage==2&&s.previous>=0&&c().criticalEscape&&now-s.lastBurst>=600){
   s.lastBurst=now;effect(p,MobEffects.SPEED,60,1);
   overlay(p,"Critical health! Escape burst - find healing.");
  }
  s.previous=stage;
 }
 BlockPos under=p.blockPosition().below();
 Config.Change current=findChange(l,under);
 boolean standing=p.onGround()&&current!=null;
 double amount=standing?Logic.movement(stage,intensity(p)):0;
 speed(p,amount);
 modifier(p,Attributes.JUMP_STRENGTH,"health",standing?(stage==0?.15:stage==2?-.2:0):0,MUL);
 if(now%10==0&&p.onGround()){
  Block block=stage==0?Blocks.MOSS_BLOCK:stage==1?Blocks.PACKED_MUD:Blocks.COAL_BLOCK;
  int r=c().radius;
  for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
   if(x*x+z*z>r*r+1)continue;
   for(int y=0;y>=-1;y--){
    BlockPos q=under.offset(x,y,z);
    if(!loaded(l,q))continue;
    Config.Change ch=findChange(l,q);
    if(ch!=null){
     if(ch.expires>now&&ch.replacement.equals(blockId(block.defaultBlockState())))
       ch.expires=Math.max(ch.expires,now+c().groundSeconds*20L);
     break;
    }
    if(natural(l.getBlockState(q))){
     change(l,q,block.defaultBlockState(),c().groundSeconds*20);
     break;
    }
   }
  }
  ring(l,p.position(),r+.4,dust(color(stage)));
 }
}
static void cleanup(UUID id){S s=states.remove(id);if(s!=null){clearSpeed(s.p);removeModifier(s.p,Attributes.JUMP_STRENGTH,"health");}}
public static void leave(UUID id){cleanup(id);}
public static void inactive(ServerPlayer p){cleanup(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))cleanup(id);}
public static List<String> hud(ServerPlayer p){
 int s=stage(p);
 return List.of("Ground: "+name(s),"Health "+fmt(p.getHealth())+" / "+fmt(p.getMaxHealth()),
 s==0?"Faster movement and higher jumps":s==1?"Slightly slower movement":"Slower movement and lower jumps");
}

public static void init(){

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(level instanceof ServerLevel l&&findChange(l,pos)!=null){
   if(player instanceof ServerPlayer p)overlay(p,"This block is temporary and will restore itself.");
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
