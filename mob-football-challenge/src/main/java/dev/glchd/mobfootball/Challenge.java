package dev.glchd.mobfootball;
import dev.glchd.mobfootball.core.*;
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
import static dev.glchd.mobfootball.ChallengeMod.*;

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

static DustParticleOptions mainDust(){return dust(c().effectColor);}
static boolean hostile(Entity e){return e instanceof Mob&&e instanceof Enemy&&!boss(e)&&e.isAlive();}
static List<Mob> foes(ServerPlayer p,double r){
 List<Mob> out=new ArrayList<>();
 for(Mob m:mobs(p.level(),p.position(),r))if(!boss(m))out.add(m);
 out.sort(Comparator.comparingDouble((Mob m)->m.distanceToSqr(p)));
 return out;
}
static Mob nearest(ServerPlayer p,double r){List<Mob> f=foes(p,r);return f.isEmpty()?null:f.get(0);}
static Mob mob(ServerPlayer p,UUID id){
 if(id==null)return null;
 Entity e=p.level().getEntity(id);
 return e instanceof Mob m&&m.isAlive()?m:null;
}
static ServerPlayer attacker(DamageSource source){
 if(extra)return null;
 return source.getEntity() instanceof ServerPlayer p&&active(p)?p:null;
}
static boolean extra;
static void hit(ServerPlayer p,LivingEntity e,double amount){
 if(!e.isAlive()||boss(e)||amount<=0||!(e.level() instanceof ServerLevel l))return;
 boolean old=extra;extra=true;
 try{e.hurtServer(l,l.damageSources().playerAttack(p),(float)amount);}finally{extra=old;}
}
static void punish(ServerPlayer p,double amount){
 if(amount<=0||!p.isAlive())return;
 boolean old=extra;extra=true;
 try{hurt(p,(float)(amount*intensity(p)));}finally{extra=old;}
}
static double hd(Vec3 a,Vec3 b){double x=a.x-b.x,z=a.z-b.z;return Math.sqrt(x*x+z*z);}
static Vec3 facing(ServerPlayer p){
 double y=Math.toRadians(p.getYRot());return new Vec3(-Math.sin(y),0,Math.cos(y));
}
static Vec3 center(Entity e){return e.position().add(0,e.getBbHeight()*.55,0);}
static void push(Entity from,Entity to,double strength,double up){
 Vec3 d=flat(from.position(),to.position()).scale(strength);
 launch(to,new Vec3(d.x,up,d.z));
}
static void burst(ServerLevel l,Vec3 at,double r){
 ring(l,at,r,mainDust());
 particles(l,mainDust(),at.x,at.y+.8,at.z,28,Math.max(.2,r*.35));
}
static void chime(ServerPlayer p,Vec3 at,float pitch){sound(p.level(),at,SoundEvents.AMETHYST_BLOCK_CHIME,pitch);}
static int interval(ServerPlayer p,int seconds){return Logic.interval(seconds,intensity(p));}
static boolean every(int n){return c().ticks%n==0;}
static boolean passable(ServerLevel l,BlockPos q){
 if(!l.isLoaded(q)||l.isOutsideBuildHeight(q))return false;
 BlockState b=l.getBlockState(q);
 return b.getCollisionShape(l,q).isEmpty()&&b.getFluidState().isEmpty();
}
static Vec3 groundAt(ServerLevel l,double x,double y,double z){
 BlockPos base=BlockPos.containing(x,y+.2,z);
 for(int k=0;k<=12;k++){
  int dy=k==0?0:(k%2==1?(k+1)/2:-(k/2));
  BlockPos q=base.offset(0,dy,0);
  if(!l.isLoaded(q))continue;
  BlockPos below=q.below();
  if(passable(l,q)&&passable(l,q.above())&&l.isLoaded(below)&&l.getBlockState(below).isFaceSturdy(l,below,Direction.UP))
   return new Vec3(q.getX()+.5,q.getY(),q.getZ()+.5);
 }
 return null;
}
static Vec3 nearbySpot(ServerPlayer p,double min,double max,double angle){
 double r=min+p.level().getRandom().nextDouble()*Math.max(0,max-min);
 return groundAt(p.level(),p.getX()+Math.cos(angle)*r,p.getY(),p.getZ()+Math.sin(angle)*r);
}
static Mob summon(ServerPlayer p,Vec3 at){
 ServerLevel l=p.level();
 if(l.getDifficulty()==net.minecraft.world.Difficulty.PEACEFUL)return null;
 int count=0;
 for(Mob m:mobs(l,p.position(),32))if(m.entityTags().contains("glchd_spawned"))count++;
 if(count>=6)return null;
 if(at==null)at=nearbySpot(p,5,9,l.getRandom().nextDouble()*Math.PI*2);
 if(at==null)return null;
 BlockPos q=BlockPos.containing(at);
 if(!passable(l,q)||!passable(l,q.above()))return null;
 EntityType<? extends Mob> type=l.dimension()==Level.NETHER?EntityTypes.MAGMA_CUBE:
   l.dimension()==Level.END?EntityTypes.ENDERMAN:EntityTypes.HUSK;
 Mob m=type.spawn(l,q,EntitySpawnReason.EVENT);
 if(m==null)return null;
 m.addTag("glchd_spawned");m.setTarget(p);
 particles(l,ParticleTypes.POOF,at.x,at.y+1,at.z,15,.4);
 return m;
}
static Block blockById(String name){
 return BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft",name));
}
static boolean put(ServerLevel l,BlockPos q,Block b,int ticks){
 if(c().changes.size()>=1200||!l.isLoaded(q)||l.isOutsideBuildHeight(q)||findChange(l,q)!=null)return false;
 BlockState old=l.getBlockState(q);
 if(!old.isAir()||!old.getFluidState().isEmpty())return false;
 if(!l.getEntitiesOfClass(LivingEntity.class,new AABB(q),LivingEntity::isAlive).isEmpty())return false;
 BlockState replacement=b.defaultBlockState();
 Config.Change ch=new Config.Change();ch.dim=dimOf(l);ch.pos=q.asLong();
 ch.original=blockId(old);ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();
 ch.originalState=old;ch.replacement=blockId(replacement);ch.expires=c().ticks+ticks;
 if(!l.setBlock(q,replacement,3))return false;
 c().changes.add(ch);return true;
}
static void expire(ServerLevel l,BlockPos q){
 Config.Change ch=findChange(l,q);
 if(ch!=null)ch.expires=c().ticks;
}
static void give(ServerPlayer p,Item item,int n){
 ItemStack s=new ItemStack(item,n);
 if(!p.getInventory().add(s)&&!s.isEmpty()){
  ServerLevel l=p.level();
  l.addFreshEntity(new ItemEntity(l,p.getX(),p.getY()+.5,p.getZ(),s));
 }
}
static void stun(Mob m,int ticks){
 m.getNavigation().stop();
 effect(m,MobEffects.SLOWNESS,ticks,5);
 effect(m,MobEffects.WEAKNESS,ticks,1);
}


static final class S{Vec3 ball,vel=Vec3.ZERO,goal;long started,cooldown,mobCooldown;int scored,conceded,hits;boolean playerBall;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void setupMatch(ServerPlayer p,S s){
 ServerLevel l=p.level();Vec3 f=facing(p);
 Vec3 front=p.position().add(f.scale(1.8));
 s.ball=new Vec3(front.x,p.getY()+.6,front.z);
 if(!passable(l,BlockPos.containing(s.ball)))s.ball=p.position().add(0,.6,0);
 Vec3 behind=p.position().subtract(f.scale(6));
 Vec3 g=groundAt(l,behind.x,behind.y,behind.z);
 s.goal=(g==null?p.position().subtract(f.scale(3)):g);
 s.vel=Vec3.ZERO;s.started=c().ticks;s.playerBall=false;
}
static void kick(ServerPlayer p,S s,Vec3 direction){
 s.vel=direction.normalize().scale(c().ballSpeed);s.playerBall=true;s.hits=0;s.cooldown=c().ticks+8;
 sound(p.level(),s.ball,SoundEvents.SLIME_SQUISH,1.5f);
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 ServerPlayer p=attacker(source);
 if(p==null||sAbsent(p)||!hostile(e))return;
 S s=st(p);
 if(s.ball.distanceTo(p.position())<5)kick(p,s,center(e).subtract(s.ball));
}
static boolean sAbsent(ServerPlayer p){S s=states.get(p.getUUID());return s==null||s.ball==null;}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();
 if(s.ball!=null&&p.position().distanceTo(s.goal)>45)s.ball=null;
 if(s.ball==null){
  if(nearest(p,20)!=null){setupMatch(p,s);overlay(p,"Mob football! Walk into the ball or hit a mob to kick it. Keep it out of the red goal.");}
  else return;
 }
 if(c().ticks-s.started>c().resetSeconds*20L&&s.vel.length()<.05)setupMatch(p,s);
 Vec3 pc=p.position().add(0,.6,0);
 if(c().ticks>=s.cooldown&&pc.distanceTo(s.ball)<1.35){
  Vec3 dir=t.moved>.01&&t.pos!=null?flat(t.pos,p.position()):facing(p);
  // Kicking aims at a visible mob near the direction of movement.
  Mob target=null;double best=.8;
  for(Mob m:foes(p,12)){
   double dot=flat(p.position(),m.position()).dot(dir);
   if(dot>best&&p.hasLineOfSight(m)){best=dot;target=m;}
  }
  Vec3 aim=target!=null?center(target).subtract(s.ball):dir;
  kick(p,s,aim);
 }
 Vec3 next=s.ball.add(s.vel);
 if(!passable(l,BlockPos.containing(next))){
  if(passable(l,BlockPos.containing(s.ball.add(s.vel.x,.65,s.vel.z)))&&passable(l,BlockPos.containing(s.ball.add(0,.65,0))))
   next=s.ball.add(s.vel.x*.5,.65,s.vel.z*.5);
  else{s.vel=new Vec3(-s.vel.x*.5,0,-s.vel.z*.5);next=s.ball;}
 }
 Vec3 down=next.add(0,-.12,0);
 if(passable(l,BlockPos.containing(down.add(0,-.4,0))))next=down;
 s.ball=next;
 s.vel=s.vel.scale(.975);
 if(s.vel.length()<.04)s.vel=Vec3.ZERO;
 if(hd(s.ball,s.goal)<1.5&&Math.abs(s.ball.y-s.goal.y)<2.5){
  s.conceded++;punish(p,c().goalDamage);
  particles(l,dust(c().goalColor),s.goal.x,s.goal.y+1,s.goal.z,35,.8);
  sound(l,s.goal,SoundEvents.ANVIL_LAND,.7f);
  overlay(p,"Mobs scored a goal!");s.ball=null;return;
 }
 if(s.vel.length()>.12){
  for(Mob m:mobs(l,s.ball,1.25)){
   if(boss(m))continue;
   if(s.playerBall){
    hit(p,m,c().ballDamage);
    Vec3 d=s.vel.normalize();launch(m,new Vec3(d.x*.8,.35,d.z*.8));
    particles(l,mainDust(),m.getX(),m.getY()+1,m.getZ(),18,.4);
    chime(p,m.position(),1.7f);
    s.scored++;s.hits++;
    Mob nextMob=null;double best=10;
    for(Mob other:mobs(l,m.position(),8))if(other!=m&&!boss(other)){
     double dist=other.distanceTo(m);if(dist<best){best=dist;nextMob=other;}
    }
    if(nextMob!=null&&s.hits<4)s.vel=center(nextMob).subtract(s.ball).normalize().scale(c().ballSpeed);
    else{s.vel=s.vel.scale(-.25);}
    // Move past the struck mob to avoid hitting it repeatedly.
    s.ball=s.ball.add(s.vel.normalize().scale(1.3));
    break;
   }
  }
 }
 if(c().mobsKick&&c().ticks>=s.mobCooldown){
  for(Mob m:mobs(l,s.ball,1.1)){
   if(boss(m))continue;
   Vec3 target=s.goal.add(0,.6,0);
   s.vel=target.subtract(s.ball).normalize().scale(c().ballSpeed*.55);
   s.playerBall=false;s.mobCooldown=c().ticks+40;
   overlay(p,"A mob kicked the ball toward its goal!");break;
  }
 }
 if(c().mobsKick&&every(20)){
  Mob closest=null;double best=8;
  for(Mob m:mobs(l,s.ball,8))if(!boss(m)&&m.distanceToSqr(s.ball)<best*best){closest=m;best=Math.sqrt(m.distanceToSqr(s.ball));}
  if(closest!=null&&s.vel.length()<.2)closest.getNavigation().moveTo(s.ball.x,s.ball.y,s.ball.z,1.1);
 }
 if(every(2)){
  particles(l,mainDust(),s.ball.x,s.ball.y,s.ball.z,5,.13);
  particles(l,ParticleTypes.END_ROD,s.ball.x,s.ball.y,s.ball.z,1,.03);
 }
 if(every(8)){
  ring(l,s.goal,1.5,dust(c().goalColor));
  for(int side=-1;side<=1;side+=2){
   Vec3 post=s.goal.add(side*1.5,0,0);
   line(l,post,post.add(0,2,0),dust(c().goalColor));
  }
 }
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 if(s.ball==null)return List.of("Ball appears when hostile mobs are near","Ball hits: "+s.scored+"  |  Mob goals: "+s.conceded);
 return List.of("Ball hits: "+s.scored+"  |  Mob goals: "+s.conceded,
 "Ball distance: "+fmt(p.position().distanceTo(s.ball)),"Defend the mobs' goal by stopping the ball");
}

static void touchTemporary(ServerPlayer p,BlockPos pos){}

public static void init(){

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(!(level instanceof ServerLevel l)||findChange(l,pos)==null)return true;
  if(player instanceof ServerPlayer p&&active(p)){
   try{touchTemporary(p,pos);}catch(Exception ex){LOG.error("Challenge block error",ex);}
  }
  return false;
 });

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
