package dev.glchd.mobdistractions;
import dev.glchd.mobdistractions.core.*;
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
import static dev.glchd.mobdistractions.ChallengeMod.*;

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

static final class D{UUID owner,item;ServerLevel level;Vec3 pos;long end;Set<UUID> mobs=new HashSet<>();}
static final List<D> distractions=new ArrayList<>();
static final Set<UUID> used=new HashSet<>();
static final Map<UUID,Long> cooldown=new HashMap<>();
static final Map<UUID,Long> immune=new HashMap<>();
static String itemId(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
static boolean chosen(ItemStack s){
 if(s.isEmpty())return false;
 if(c().items==0)return true;
 if(c().items==1){
  String id=itemId(s);
  return s.has(net.minecraft.core.component.DataComponents.FOOD)||id.contains("gold")||id.contains("diamond")
   ||id.contains("emerald")||id.contains("netherite")||id.equals("minecraft:bone")||id.equals("minecraft:iron_ingot");
 }
 String id=itemId(s);
 for(String part:c().customItems.split(",")){
  String v=part.trim().toLowerCase(Locale.ROOT);
  if(!v.contains(":"))v="minecraft:"+v;
  if(v.equals(id))return true;
 }
 return false;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 if(c().ticks%5!=0)return;
 ServerLevel l=p.level();double r=c().radius;long now=c().ticks;
 List<ItemEntity> items=l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(r),
   it->it.isAlive()&&!it.getItem().isEmpty()&&it.distanceToSqr(p)<=r*r);
 items.sort(Comparator.comparingInt(ItemEntity::getAge));
 for(ItemEntity it:items){
  if(used.contains(it.getUUID())||it.getAge()>100)continue;
  boolean thrown=it.getOwner()==p;
  if(!thrown&&!(c().allDrops&&!(it.getOwner() instanceof ServerPlayer)))continue;
  if(!chosen(it.getItem()))continue;
  if(cooldown.getOrDefault(p.getUUID(),0L)>now)continue;
  used.add(it.getUUID());
  D d=new D();d.owner=p.getUUID();d.item=it.getUUID();d.level=l;d.pos=it.position();
  d.end=now+Logic.duration(c().duration,intensity(p));
  for(Mob m:mobs(l,d.pos,r)){
   if(boss(m)||m.isNoAi()||immune.getOrDefault(m.getUUID(),0L)>now)continue;
   boolean taken=false;for(D other:distractions)if(other.mobs.contains(m.getUUID())){taken=true;break;}
   if(!taken)d.mobs.add(m.getUUID());
  }
  distractions.add(d);cooldown.put(p.getUUID(),now+c().cooldown*20L);
  sound(l,d.pos,SoundEvents.NOTE_BLOCK_PLING.value(),1.2f);
  ring(l,d.pos,1,dust(c().effectColor));
  overlay(p,d.mobs.isEmpty()?"Item thrown as bait, but no hostile mobs noticed.":"Distracted "+d.mobs.size()+" hostile mob"+(d.mobs.size()==1?"":"s")+"!");
 }
 if(c().naturalAttraction&&now%40==0){
  for(ItemEntity it:items){
   if(it.getOwner() instanceof ServerPlayer||it.getAge()>200)continue;
   for(Mob m:mobs(l,it.position(),6)){
    if(boss(m)||m.isNoAi()||m.getTarget()!=null||distracted(m.getUUID()))continue;
    m.getNavigation().moveTo(it.getX(),it.getY(),it.getZ(),.9);
    particles(l,dust(c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.3,m.getZ(),2,.1);
   }
   break;
  }
 }
}
static boolean distracted(UUID id){for(D d:distractions)if(d.mobs.contains(id))return true;return false;}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 Iterator<D> it=distractions.iterator();
 while(it.hasNext()){
  D d=it.next();ServerPlayer p=server.getPlayerList().getPlayer(d.owner);
  Entity item=d.level.getEntity(d.item);
  if(p==null||!active(p)||p.level()!=d.level||item==null||!item.isAlive()||now>=d.end){
   finish(d,p,item!=null&&item.isAlive()&&now>=d.end);it.remove();continue;
  }
  d.pos=item.position();
  if(now%5!=0)continue;
  particles(d.level,dust(c().effectColor),d.pos.x,d.pos.y+.4,d.pos.z,5,.25);
  List<Mob> arrived=new ArrayList<>();
  for(UUID id:d.mobs){
   Entity e=d.level.getEntity(id);
   if(!(e instanceof Mob m)||!m.isAlive())continue;
   m.setTarget(null);
   if(m.distanceToSqr(d.pos)>2.5)m.getNavigation().moveTo(d.pos.x,d.pos.y,d.pos.z,1.15);
   else{m.getNavigation().stop();arrived.add(m);}
   if(now%20==0)particles(d.level,dust(c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.3,m.getZ(),3,.15);
  }
  if(c().fight&&arrived.size()>=2&&now%20==0){
   for(int i=0;i+1<arrived.size();i+=2){
    Mob a=arrived.get(i),b=arrived.get(i+1);
    if(a.distanceToSqr(b)>9)continue;
    Mob attacker=(now/20)%2==0?a:b,victim=attacker==a?b:a;
    // Quarrels leave at least half a heart, so bait does not automatically kill mobs.
    float dmg=Math.min(2,Math.max(0,victim.getHealth()-1));
    if(dmg>0)victim.hurtServer(d.level,d.level.damageSources().mobAttack(attacker),dmg);
    particles(d.level,ParticleTypes.ANGRY_VILLAGER,a.getX(),a.getY()+a.getBbHeight()+.3,a.getZ(),2,.2);
    particles(d.level,ParticleTypes.CRIT,victim.getX(),victim.getY()+1,victim.getZ(),6,.2);
   }
  }
 }
 if(now%200==0){
  used.removeIf(id->{Entity e=findEntity(id);return e==null||!e.isAlive();});
  immune.values().removeIf(v->v<=now);
 }
}
static void finish(D d,ServerPlayer p,boolean expire){
 for(UUID id:d.mobs){
  immune.put(id,c().ticks+60);
  Entity e=d.level.getEntity(id);
  if(e instanceof Mob m&&m.isAlive()){
   m.getNavigation().stop();
   if(expire&&p!=null&&active(p)&&p.level()==d.level&&m.hasLineOfSight(p)&&p.distanceToSqr(m)<c().radius*c().radius){
    m.setTarget(p);
    particles(d.level,dust(c().alertColor),m.getX(),m.getY()+m.getBbHeight()+.3,m.getZ(),4,.15);
   }
  }
 }
}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(!c().enabled)return true;
 if(e instanceof ServerPlayer&&source.getEntity() instanceof Mob m&&distracted(m.getUUID())&&!boss(m))return false;
 return true;
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 // Hitting a distracted mob breaks its distraction.
 if(c().enabled&&e instanceof Mob m&&source.getEntity() instanceof ServerPlayer p&&active(p)){
  for(D d:distractions)if(d.mobs.remove(m.getUUID())){
   immune.put(m.getUUID(),c().ticks+60);m.setTarget(p);
   particles(p.level(),dust(c().alertColor),m.getX(),m.getY()+m.getBbHeight()+.3,m.getZ(),4,.15);
  }
 }
}
public static void leave(UUID id){
 Iterator<D> it=distractions.iterator();
 while(it.hasNext()){D d=it.next();if(d.owner.equals(id)){finish(d,null,false);it.remove();}}
 cooldown.remove(id);
}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void stop(){for(D d:distractions)finish(d,null,false);clear();}
public static void clear(){distractions.clear();used.clear();cooldown.clear();immune.clear();}
public static List<String> hud(ServerPlayer p){
 int n=0;long end=0;
 for(D d:distractions)if(d.owner.equals(p.getUUID())){n+=d.mobs.size();end=Math.max(end,d.end);}
 long cd=cooldown.getOrDefault(p.getUUID(),0L)-c().ticks;
 return List.of(n>0?"Distracted mobs: "+n+" - "+time(end-c().ticks):"Throw an item to distract hostile mobs",
  cd>0?"Next distraction in "+time(cd):"Distraction ready",
  c().items==0?"Bait: any thrown item":c().items==1?"Bait: food and valuables":"Bait: custom item list");
}

public static void init(){

}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}

public static void reset(){clear();}
}
