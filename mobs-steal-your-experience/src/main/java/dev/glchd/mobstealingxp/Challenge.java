package dev.glchd.mobstealingxp;
import dev.glchd.mobstealingxp.core.*;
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
import static dev.glchd.mobstealingxp.ChallengeMod.*;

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

static final String RETURNED="glchd_returned_xp";
static final Map<UUID,Mob> tracked=new HashMap<>();
static int orbValue(ServerLevel l,ExperienceOrb orb){
 try{
  var out=net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess());
  orb.saveWithoutId(out);
  var tag=out.buildResult();
  int count=Math.max(1,tag.getIntOr("Count",1));
  return Math.max(0,orb.getValue()*count);
 }catch(Exception e){return Math.max(0,orb.getValue());}
}
public static void serverTick(MinecraftServer s){
 long now=c().ticks;
 if(now%5!=0)return;
 Set<UUID> seen=new HashSet<>();
 for(ServerPlayer p:s.getPlayerList().getPlayers()){
  if(!active(p))continue;
  ServerLevel l=p.level();
  for(Mob m:mobs(l,p.position(),32)){
   if(boss(m)||!seen.add(m.getUUID()))continue;
   String key=m.getUUID().toString();
   int stored=c().savedData.getOrDefault(key,0);
   double r=c().radius;
   List<ExperienceOrb> orbs=l.getEntitiesOfClass(ExperienceOrb.class,m.getBoundingBox().inflate(r),
     o->o.isAlive()&&!o.entityTags().contains(RETURNED)&&o.distanceToSqr(m)<=r*r);
   for(ExperienceOrb orb:orbs){
    Vec3 center=m.position().add(0,m.getBbHeight()*.55,0);
    Vec3 d=center.subtract(orb.position());
    double dist=d.length();
    if(dist<1.5){
     int value=orbValue(l,orb);
     orb.discard();
     if(value>0){stored+=value;c().savedData.put(key,stored);particles(l,dust(c().effectColor),center.x,center.y,center.z,8,.3);}
    }else{
     double speed=Math.min(1.2,Math.min(dist*.6,.45*Math.sqrt(intensity(p))));
     orb.setDeltaMovement(d.normalize().scale(speed));
     orb.syncVelocity=true;
     if(now%10==0)particles(l,dust(c().effectColor),orb.getX(),orb.getY(),orb.getZ(),2,.05);
    }
   }
   if(stored>0){tracked.put(m.getUUID(),m);apply(m,stored,intensity(p));}
  }
 }
 tracked.entrySet().removeIf(e->!e.getValue().isAlive()||e.getValue().isRemoved());
}
static int levelOf(int xp){return Logic.level(xp,c().xpPerLevel,c().maxLevel);}
static void apply(Mob m,int xp,double intensity){
 int lv=levelOf(xp);
 double add=lv*c().boost/100.0*Math.sqrt(intensity);
 float before=m.getMaxHealth();
 modifier(m,Attributes.MAX_HEALTH,"xp_health",add,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(m,Attributes.ATTACK_DAMAGE,"xp_damage",add*.6,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(m,Attributes.MOVEMENT_SPEED,"xp_speed",Math.min(.5,lv*.025),AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 if(m.getMaxHealth()>before)m.heal(m.getMaxHealth()-before);
 Component name=m.getCustomName();
 String wanted="Lv "+lv+" "+m.getType().getDescription().getString()+" - "+xp+" XP";
 // Only replace names that this challenge created, or assign a name to unnamed mobs.
 if(name==null||m.entityTags().contains("glchd_xp_named")){
  if(name==null||!name.getString().equals(wanted)){
   boolean leveled=name!=null&&!name.getString().startsWith("Lv "+lv+" ");
   m.setCustomName(Component.literal(wanted));m.setCustomNameVisible(true);m.addTag("glchd_xp_named");
   if((leveled||name==null)&&lv>0&&m.level() instanceof ServerLevel l){
    ring(l,m.position(),.9,dust(c().effectColor));
    sound(l,m.position(),SoundEvents.EXPERIENCE_ORB_PICKUP,.7f);
   }
  }
 }
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(!c().stealOnHit||!(e instanceof ServerPlayer p)||!active(p))return;
 if(!(source.getEntity() instanceof Mob m)||!(m instanceof Enemy)||boss(m)||!m.isAlive())return;
 int have=Logic.total(p.experienceLevel,p.experienceProgress);
 int take=Math.min(have,Math.max(1,(int)Math.round(c().hitAmount*intensity(p))));
 if(take<=0)return;
 int left=have-take;
 p.setExperienceLevels(0);p.setExperiencePoints(0);p.totalExperience=0;
 if(left>0)p.giveExperiencePoints(left);
 String key=m.getUUID().toString();
 int stored=c().savedData.getOrDefault(key,0)+take;
 c().savedData.put(key,stored);tracked.put(m.getUUID(),m);
 line(p.level(),p.position().add(0,1,0),m.position().add(0,m.getBbHeight()*.6,0),dust(c().effectColor));
 apply(m,stored,intensity(p));
 overlay(p,m.getType().getDescription().getString()+" stole "+take+" XP. Defeat it to get it back!");
}
static void clearModifiers(LivingEntity m){
 removeModifier(m,Attributes.MAX_HEALTH,"xp_health");
 removeModifier(m,Attributes.ATTACK_DAMAGE,"xp_damage");
 removeModifier(m,Attributes.MOVEMENT_SPEED,"xp_speed");
 if(m.isAlive()&&m.getHealth()>m.getMaxHealth())m.setHealth(m.getMaxHealth());
 if(m.entityTags().contains("glchd_xp_named")){
  m.setCustomName(null);m.setCustomNameVisible(false);m.removeTag("glchd_xp_named");
 }
}
static void release(LivingEntity m){
 Integer xp=c().savedData.remove(m.getUUID().toString());
 tracked.remove(m.getUUID());
 clearModifiers(m);
 if(xp==null||xp<=0||!(m.level() instanceof ServerLevel l))return;
 int remaining=xp;
 while(remaining>0){
  int value=Math.min(remaining,remaining>100?Math.max(10,remaining/8):10);
  ExperienceOrb orb=new ExperienceOrb(l,m.getX(),m.getY()+.5,m.getZ(),value);
  orb.addTag(RETURNED);l.addFreshEntity(orb);
  remaining-=value;
 }
 ring(l,m.position(),1,dust(c().effectColor));
 particles(l,ParticleTypes.HAPPY_VILLAGER,m.getX(),m.getY()+.8,m.getZ(),12,.4);
 sound(l,m.position(),SoundEvents.PLAYER_LEVELUP,1.4f);
}
public static void death(LivingEntity e,DamageSource source){
 if(c().savedData.containsKey(e.getUUID().toString()))release(e);
}
static void releaseLoaded(){
 if(server()==null)return;
 List<LivingEntity> found=new ArrayList<>();
 for(ServerLevel l:server().getAllLevels())
  for(Entity e:l.getAllEntities())if(e instanceof LivingEntity m&&c().savedData.containsKey(m.getUUID().toString()))found.add(m);
 for(LivingEntity m:found)release(m);
}
public static void stop(){
 if(c().dropOnStop)releaseLoaded();
 else for(Mob m:tracked.values())clearModifiers(m);
 clear();
}
public static void clear(){tracked.clear();}
public static void reset(){releaseLoaded();clear();}
public static List<String> hud(ServerPlayer p){
 int n=0,total=0;
 for(Mob m:mobs(p.level(),p.position(),32)){
  Integer xp=c().savedData.get(m.getUUID().toString());
  if(xp!=null){n++;total+=xp;}
 }
 return List.of("Mobs nearby holding XP: "+n,"Stolen experience: "+total+" XP");
}

public static void init(){

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}

}
