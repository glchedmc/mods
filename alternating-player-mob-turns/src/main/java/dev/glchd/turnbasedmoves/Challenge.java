package dev.glchd.turnbasedmoves;
import dev.glchd.turnbasedmoves.core.*;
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
import static dev.glchd.turnbasedmoves.ChallengeMod.*;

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


static final class S{long start=-1;int actions;boolean lastPlayer=true;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){
 S s=states.get(p.getUUID());
 if(s==null){s=new S();s.start=c().ticks;states.put(p.getUUID(),s);}
 return s;
}
static boolean playerTurn(ServerPlayer p){return Logic.playerTurn(c().ticks-st(p).start,c().playerSeconds*20L,interval(p,c().mobSeconds));}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);boolean mine=playerTurn(p);
 if(mine!=s.lastPlayer){
  s.lastPlayer=mine;
  if(mine){s.actions=0;overlay(p,"Your turn! Hostile mobs are slowed.");chime(p,p.position(),1.6f);}
  else{overlay(p,"Mobs' turn! Defend yourself.");chime(p,p.position(),.6f);}
 }
 if(t.jumped)use(p);
 if(every(10)){
  for(Mob m:foes(p,24)){
   if(mine){
    effect(m,MobEffects.SLOWNESS,15,3);
   }else{
    effect(m,MobEffects.SPEED,15,intensity(p)>1.5?1:0);
    if(every(20))particles(p.level(),dust(c().mobTurnColor),m.getX(),m.getY()+m.getBbHeight()+.2,m.getZ(),2,.15);
   }
  }
  if(mine&&(!c().limitedActions||s.actions<c().actionLimit))effect(p,MobEffects.HASTE,15,1);
  ring(p.level(),p.position(),1.0,mine?mainDust():dust(c().mobTurnColor));
 }
}
static void use(ServerPlayer p){
 S s=st(p);
 if(playerTurn(p)){
  s.actions++;
  if(c().limitedActions&&s.actions==c().actionLimit)overlay(p,"You used all your bonus actions this turn.");
 }
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){use(p);}
static void placed(ServerPlayer p,BlockPos pos,BlockState state){use(p);}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(!c().enabled||extra||c().attackDuringMobTurn)return true;
 ServerPlayer p=attacker(source);
 if(p!=null&&hostile(e)&&!playerTurn(p)){overlay(p,"Wait for your turn to attack.");return false;}
 return true;
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 ServerPlayer p=attacker(source);
 if(p!=null&&hostile(e)){
  boolean bonus=playerTurn(p)&&(!c().limitedActions||st(p).actions<c().actionLimit);
  use(p);
  if(bonus&&e.isAlive()){hit(p,e,2);particles(p.level(),mainDust(),e.getX(),e.getY()+1,e.getZ(),10,.3);}
 }
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();placementQueue.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);long a=c().playerSeconds*20L,b=interval(p,c().mobSeconds);
 long phase=(c().ticks-s.start)%(a+b);
 boolean mine=phase<a;
 return List.of(mine?"YOUR TURN":"MOBS' TURN","Time left: "+time(mine?a-phase:a+b-phase),
 "Bonus actions: "+Math.max(0,c().actionLimit-s.actions)+" / "+c().actionLimit);
}

static void touchTemporary(ServerPlayer p,BlockPos pos){}


record Placement(ServerPlayer p,ServerLevel l,Block block,List<BlockPos> qs,List<BlockState> before,long tick){}
static final List<Placement> placementQueue=new ArrayList<>();
static void checkPlacements(){
 if(placementQueue.isEmpty())return;
 List<Placement> copy=new ArrayList<>(placementQueue);placementQueue.clear();
 for(Placement q:copy){
  if(!active(q.p())||q.p().level()!=q.l())continue;
  for(int i=1;i>=0;i--){
   BlockPos pos=q.qs().get(i);
   BlockState now=q.l().isLoaded(pos)?q.l().getBlockState(pos):null;
   if(now!=null&&now!=q.before().get(i)&&now.getBlock()==q.block()){
    placed(q.p(),pos,now);break;
   }
  }
 }
}

public static void init(){

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(!(level instanceof ServerLevel l)||findChange(l,pos)==null)return true;
  if(player instanceof ServerPlayer p&&active(p)){
   try{touchTemporary(p,pos);}catch(Exception ex){LOG.error("Challenge block error",ex);}
  }
  return false;
 });

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(player instanceof ServerPlayer p&&level instanceof ServerLevel l&&active(p)){
   ItemStack stack=p.getItemInHand(hand);
   if(!stack.isEmpty()&&stack.getItem() instanceof BlockItem bi){
    List<BlockPos> qs=List.of(hit.getBlockPos().immutable(),hit.getBlockPos().relative(hit.getDirection()).immutable());
    List<BlockState> before=new ArrayList<>();
    for(BlockPos q:qs)before.add(l.isLoaded(q)?l.getBlockState(q):null);
    placementQueue.add(new Placement(p,l,bi.getBlock(),qs,before,c().ticks));
   }
  }
  return net.minecraft.world.InteractionResult.PASS;
 });

}

public static void serverTick(MinecraftServer s){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
