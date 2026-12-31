package dev.glchd.mobbuildingcopies;
import dev.glchd.mobbuildingcopies.core.*;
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
import static dev.glchd.mobbuildingcopies.ChallengeMod.*;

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


static final class Copy{UUID builder;BlockPos center;Block block;long buildAt;List<BlockPos> blocks=new ArrayList<>();boolean built;String dim;}
static final class S{List<Copy> copies=new ArrayList<>();long next;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void placed(ServerPlayer p,BlockPos pos,BlockState state){
 S s=st(p);
 if(c().ticks<s.next||s.copies.size()>=3)return;
 Mob builder=null;
 for(Mob m:foes(p,c().copyRadius+3)){
  if(m.distanceToSqr(Vec3.atCenterOf(pos))<=c().copyRadius*c().copyRadius&&p.hasLineOfSight(m)){builder=m;break;}
 }
 if(builder==null)return;
 Vec3 g=groundAt(p.level(),p.getX(),p.getY(),p.getZ());
 if(g==null)return;
 Copy q=new Copy();q.builder=builder.getUUID();q.center=BlockPos.containing(g);q.block=state.getBlock();
 q.buildAt=c().ticks+c().warningSeconds*20L;q.dim=dimOf(p.level());
 s.copies.add(q);s.next=c().ticks+interval(p,c().copySeconds);
 overlay(p,"A hostile mob is copying your block! Defeat it or move away.");
 sound(p.level(),p.position(),SoundEvents.NOTE_BLOCK_BASS.value(),.8f);
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();
 Iterator<Copy> it=s.copies.iterator();
 while(it.hasNext()){
  Copy q=it.next();Vec3 at=Vec3.atBottomCenterOf(q.center);
  if(!q.built){
   if(mob(p,q.builder)==null){it.remove();overlay(p,"The copying mob is gone. Copy canceled.");continue;}
   if(every(5)){
    ring(l,at,2,dust(c().warningColor));
    Mob m=mob(p,q.builder);if(m!=null)line(l,center(m),at.add(0,.3,0),mainDust());
   }
   if(c().ticks>=q.buildAt){
    int life=c().structureLifetime*20;
    Block b=safeBlock(l,q.center,q.block);
    for(int y=0;y<2;y++)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
     if(Math.max(Math.abs(dx),Math.abs(dz))!=2)continue;
     // Leave a low opening so the trap can always be escaped.
     if(y==1&&dx==2&&dz==0)continue;
     if(y==0&&dx==2&&dz==0)continue;
     BlockPos pos=q.center.offset(dx,y,dz);
     if(put(l,pos,b,life))q.blocks.add(pos);
    }
    if(c().closeTop)for(int dx=-1;dx<=1;dx++){
     BlockPos pos=q.center.offset(dx,2,0);if(put(l,pos,b,life))q.blocks.add(pos);
    }
    if(q.blocks.isEmpty()){it.remove();continue;}
    q.built=true;q.buildAt=c().ticks+life;
    particles(l,new BlockParticleOption(ParticleTypes.BLOCK,b.defaultBlockState()),at.x,at.y+1,at.z,35,1.5);
    sound(l,at,SoundEvents.ANVIL_LAND,1.2f);
   }
  }else if(c().ticks>=q.buildAt){erase(l,q);it.remove();}
 }
}
static Block safeBlock(ServerLevel l,BlockPos pos,Block b){
 BlockState st=b.defaultBlockState();
 if(st.hasBlockEntity()||!st.isCollisionShapeFullBlock(l,pos)||b==Blocks.MAGMA_BLOCK||b==Blocks.TNT||b==Blocks.SAND||b==Blocks.GRAVEL||b==Blocks.RED_SAND)return Blocks.COBBLESTONE;
 return b;
}
static void erase(ServerLevel l,Copy q){for(BlockPos b:q.blocks)expire(l,b);q.blocks.clear();}
static void touchTemporary(ServerPlayer p,BlockPos pos){
 ServerLevel l=p.level();
 for(Map.Entry<UUID,S> en:states.entrySet()){
  Iterator<Copy> it=en.getValue().copies.iterator();
  while(it.hasNext()){
   Copy q=it.next();
   if(q.built&&q.dim.equals(dimOf(l))&&q.blocks.contains(pos)){
    erase(l,q);it.remove();
    Entity e=l.getEntity(q.builder);
    if(e instanceof Mob m&&m.isAlive()){stun(m,80);hit(p,m,4);}
    burst(l,Vec3.atBottomCenterOf(q.center),2);
    overlay(p,"Copied structure destroyed! Its builder is stunned.");return;
   }
  }
 }
}
public static void leave(UUID id){
 S s=states.remove(id);
 if(s!=null)for(Copy q:s.copies)for(Config.Change ch:c().changes)
  if(ch.dim.equals(q.dim)&&q.blocks.contains(BlockPos.of(ch.pos)))ch.expires=c().ticks;
}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))leave(id);states.clear();placementQueue.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);int waiting=0,built=0;
 for(Copy q:s.copies){if(q.built)built++;else waiting++;}
 return List.of("Incoming copies: "+waiting,"Copied structures: "+built,"Break one copied block to destroy it");
}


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
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
