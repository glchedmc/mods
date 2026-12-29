package dev.glchd.torchlifespan;
import dev.glchd.torchlifespan.core.Config.Saved;
import dev.glchd.torchlifespan.core.Config.Torch;
import dev.glchd.torchlifespan.core.Config.Dark;
import dev.glchd.torchlifespan.core.*;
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
import static dev.glchd.torchlifespan.ChallengeMod.*;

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

record Pending(ServerPlayer p,ServerLevel l,BlockPos pos,BlockState before){}
static final List<Pending> pendingPlacements=new ArrayList<>();
static final Map<UUID,Mob> boosted=new HashMap<>();
static boolean isTorch(BlockState b){
 Block k=b.getBlock();
 return k==Blocks.TORCH||k==Blocks.WALL_TORCH||k==Blocks.SOUL_TORCH||k==Blocks.SOUL_WALL_TORCH
  ||k==Blocks.COPPER_TORCH||k==Blocks.COPPER_WALL_TORCH;
}
static Config.Torch find(ServerLevel l,BlockPos pos){
 String d=dimOf(l);long n=pos.asLong();
 for(Config.Torch t:c().savedData.torches)if(t.pos==n&&t.dim.equals(d))return t;
 return null;
}
static ServerLevel world(String dim){
 for(ServerLevel l:server().getAllLevels())if(dimOf(l).equals(dim))return l;
 return null;
}
static long lifetime(ServerPlayer p){return Logic.lifetime(c().lifespan,intensity(p));}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 Config.Torch t=find(p.level(),pos);if(t!=null)c().savedData.torches.remove(t);
}
public static void serverTick(MinecraftServer s){
 for(Pending q:pendingPlacements){
  BlockState b=q.l.getBlockState(q.pos);
  if(!isTorch(b)||find(q.l,q.pos)!=null)continue;
  Config.Torch t=new Config.Torch();t.dim=dimOf(q.l);t.pos=q.pos.asLong();t.block=blockId(b);
  t.owner=q.p.getUUID().toString();t.initial=lifetime(q.p);t.remaining=t.initial;
  c().savedData.torches.add(t);
  // A new torch dispels darkness from nearby expired torches.
  c().savedData.dark.removeIf(d->d.dim.equals(t.dim)&&BlockPos.of(d.pos).distSqr(q.pos)<=16);
 }
 pendingPlacements.clear();
 long now=c().ticks;
 if(now%10!=0)return;

 Iterator<Config.Torch> it=c().savedData.torches.iterator();
 boolean changed=false;
 while(it.hasNext()){
  Config.Torch t=it.next();ServerLevel l=world(t.dim);if(l==null)continue;
  BlockPos pos=BlockPos.of(t.pos);
  if(!l.isLoaded(pos))continue;
  BlockState b=l.getBlockState(pos);
  if(!blockId(b).equals(t.block)){it.remove();continue;}
  t.remaining=Math.max(0,t.remaining-10);
  Vec3 top=new Vec3(pos.getX()+.5,pos.getY()+.7,pos.getZ()+.5);
  if(t.remaining<=0){
   l.setBlock(pos,b.getFluidState().isEmpty()?Blocks.AIR.defaultBlockState():Blocks.WATER.defaultBlockState(),3);
   it.remove();changed=true;
   Config.Dark d=new Config.Dark();d.dim=t.dim;d.pos=t.pos;d.remaining=c().darkSeconds*20L;
   if(c().savedData.dark.size()>=200)c().savedData.dark.remove(0);
   c().savedData.dark.add(d);
   particles(l,ParticleTypes.LARGE_SMOKE,top.x,top.y,top.z,12,.12);
   particles(l,ParticleTypes.ASH,top.x,top.y,top.z,16,.3);
   sound(l,top,SoundEvents.FIRE_EXTINGUISH,1f);
   if(c().dropStick){
    ItemEntity item=new ItemEntity(l,top.x,top.y-.3,top.z,new ItemStack(Items.STICK));
    item.setDefaultPickUpDelay();l.addFreshEntity(item);
   }
   ServerPlayer owner=null;
   try{owner=s.getPlayerList().getPlayer(UUID.fromString(t.owner));}catch(Exception ignored){}
   if(owner!=null&&owner.level()==l&&owner.distanceToSqr(top)<48*48)
    overlay(owner,"A torch burned out. Replace it to drive back the darkness!");
  }else if(t.remaining<=c().warning*20L){
   particles(l,ParticleTypes.SMOKE,top.x,top.y,top.z,3,.08);
   particles(l,dust(c().effectColor),top.x,top.y+.15,top.z,3,.12);
  }
 }

 Set<UUID> seen=new HashSet<>();
 Iterator<Config.Dark> di=c().savedData.dark.iterator();
 while(di.hasNext()){
  Config.Dark d=di.next();d.remaining-=10;
  if(d.remaining<=0){di.remove();continue;}
  ServerLevel l=world(d.dim);if(l==null)continue;
  Vec3 center=Vec3.atCenterOf(BlockPos.of(d.pos));
  boolean nearby=false;
  double intensity=1;
  for(ServerPlayer p:l.players()){
   if(active(p)&&p.distanceToSqr(center)<64*64){nearby=true;intensity=Math.max(intensity,ChallengeMod.intensity(p));}
  }
  if(!nearby)continue;
  if(now%20==0){
   for(int i=0;i<6;i++){
    double a=l.getRandom().nextDouble()*Math.PI*2,rr=l.getRandom().nextDouble()*c().darkRadius;
    particles(l,ParticleTypes.SQUID_INK,center.x+Math.cos(a)*rr,center.y+.2,center.z+Math.sin(a)*rr,1,.1);
   }
   ring(l,center.add(0,-.45,0),c().darkRadius,dust(c().darkColor));
  }
  for(Mob m:mobs(l,center,c().darkRadius)){
   if(boss(m)||!darkAt(l,m.blockPosition()))continue;
   seen.add(m.getUUID());boosted.put(m.getUUID(),m);
   modifier(m,Attributes.MOVEMENT_SPEED,"darkness_speed",Logic.speed(c().speedBoost,intensity),AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
   if(now%20==0)particles(l,dust(c().darkColor),m.getX(),m.getY()+m.getBbHeight()*.6,m.getZ(),4,.3);
  }
 }
 Iterator<Map.Entry<UUID,Mob>> bi=boosted.entrySet().iterator();
 while(bi.hasNext()){
  var e=bi.next();
  if(!seen.contains(e.getKey())){removeModifier(e.getValue(),Attributes.MOVEMENT_SPEED,"darkness_speed");bi.remove();}
 }
 if(changed)save();
}
static boolean darkAt(ServerLevel l,BlockPos pos){
 int block=l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,pos);
 int raw=l.getMaxLocalRawBrightness(pos);
 return block<=7&&raw<=7;
}
public static void clear(){
 for(Mob m:boosted.values())removeModifier(m,Attributes.MOVEMENT_SPEED,"darkness_speed");
 boosted.clear();pendingPlacements.clear();
}
public static void reset(){clear();c().savedData=new Config.Saved();}
public static List<String> hud(ServerPlayer p){
 Config.Torch nearest=null;double best=Double.MAX_VALUE;ServerLevel l=p.level();String dim=dimOf(l);
 int count=0;
 for(Config.Torch t:c().savedData.torches)if(t.dim.equals(dim)){
  double d=BlockPos.of(t.pos).distSqr(p.blockPosition());
  if(d<32*32)count++;
  if(d<best){best=d;nearest=t;}
 }
 boolean danger=false;
 for(Config.Dark d:c().savedData.dark)if(d.dim.equals(dim)&&Vec3.atCenterOf(BlockPos.of(d.pos)).distanceToSqr(p.position())<=c().darkRadius*c().darkRadius){danger=true;break;}
 return List.of(nearest==null?"No tracked torches nearby":"Nearest torch burns out in "+time(nearest.remaining),
  "Tracked torches nearby: "+count,
  danger?"Dark zone: replace the expired torch":"Torches last "+time(lifetime(p)));
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(!(player instanceof ServerPlayer p)||level.isClientSide()||!active(p))return net.minecraft.world.InteractionResult.PASS;
  ServerLevel l=p.level();BlockPos clicked=hit.getBlockPos();
  ItemStack stack=p.getItemInHand(hand);
  Config.Torch existing=find(l,clicked);
  if(c().refuel&&existing!=null&&(stack.is(Items.COAL)||stack.is(Items.CHARCOAL))){
   existing.remaining=lifetime(p);existing.initial=existing.remaining;
   stack.consume(1,p);
   particles(l,ParticleTypes.FLAME,clicked.getX()+.5,clicked.getY()+.7,clicked.getZ(),12,.12);
   sound(l,Vec3.atCenterOf(clicked),SoundEvents.FLINTANDSTEEL_USE,1f);
   overlay(p,"Torch refueled for "+time(existing.remaining));
   save();
   return net.minecraft.world.InteractionResult.SUCCESS;
  }
  if(stack.is(Items.TORCH)||(c().includeSoul&&(stack.is(Items.SOUL_TORCH)||stack.is(Items.COPPER_TORCH)))){
   for(BlockPos q:List.of(clicked,clicked.relative(hit.getDirection()))){
    if(l.isLoaded(q)&&!isTorch(l.getBlockState(q))){
     Pending pending=new Pending(p,l,q.immutable(),l.getBlockState(q));
     pendingPlacements.add(pending);
    }
   }
  }
  return net.minecraft.world.InteractionResult.PASS;
 });

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
