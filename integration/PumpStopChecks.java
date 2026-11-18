package runtimechecks;

import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Real GT pump ticks and BC oil blocks in an isolated world; no production access. */
public final class PumpStopChecks extends PumpChecks {
    static class StopBase extends PumpBase {
        int stops;
        StopBase() throws Exception { super(); }
        @Override public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            if (m.getName().equals("disableWorking")) {
                allowed=false; stops++;
                tile.getClass().getMethod("onDisableWorking").invoke(tile);
                return null;
            }
            return super.invoke(p,m,a);
        }
    }
    static Map<String,Object> scenario(int speed, String mode, boolean baseline) throws Exception {
        config(speed,mode);
        StopBase b=new StopBase();
        Object p=cloneMachine(prototype("gregtech.common.tileentities.machines.basic.MTEPump",2),b);
        Object blocks=get(c("net.minecraft.block.Block"),"blockRegistry","field_149771_c");
        Object oil=call(blocks,"getObject","func_82594_a",new Class<?>[]{String.class},"BuildCraft|Energy:blockOil");
        Object air=get(c("net.minecraft.init.Blocks"),"air","field_150350_a");
        Object stone=get(c("net.minecraft.init.Blocks"),"stone","field_150348_b");
        Object tip=get(c("gregtech.common.misc.DrillingLogicDelegate"),"MINING_PIPE_TIP_BLOCK");
        Object pipe=get(c("gregtech.common.misc.DrillingLogicDelegate"),"MINING_PIPE_BLOCK");
        for(int x=-3;x<=3;x++) for(int y=-3;y<=0;y++) place(b,x,y,air,0);
        place(b,0,-1,pipe,0);place(b,0,-2,tip,0);place(b,0,-3,stone,0);
        set(p,"mPrimaryPumpedBlock",oil);set(p,"mSecondaryPumpedBlock",oil);
        Object stack=copyStack(get(c("gregtech.common.misc.DrillingLogicDelegate"),"MINING_PIPE_STACK"));
        count.setInt(stack,64);((Object[])get(p,"mInventory"))[(Integer)p.getClass().getMethod("getInputSlot").invoke(p)]=stack;
        Collection queue=(Collection)get(p,"mPumpList");
        boolean empty=mode.equals("exhausted"), manual=mode.equals("manual"), stale=mode.equals("stale");
        if(!empty){
            place(b,1,-1,oil,0);place(b,1,-2,oil,0);place(b,2,-2,oil,0);
            queue.add(c("net.minecraft.world.ChunkPosition").getConstructor(int.class,int.class,int.class).newInstance(b.x+1,b.y-1,b.z));
        }
        if(stale){queue.clear();place(b,1,-1,air,0);set(p,"mPumpTimer",500);}
        if(manual)b.allowed=false;
        boolean removed=false;
        int outputFluid=0, firstStop=0;
        List<Object> trace=new ArrayList<Object>();
        for(int t=1;t<=220;t++) {
            long spent=b.spent;int before=queue.size();post(p,b,t);
            Object f=fluid(p);if(f!=null){outputFluid+=((Number)get(f,"amount")).intValue();clearFluid(p);}
            if(before!=queue.size()||spent!=b.spent||(!b.allowed&&firstStop==0)){
                Map<String,Object> event=new LinkedHashMap<String,Object>();event.put("tick",b.timer);event.put("queue",queue.size());event.put("allowed",b.allowed);event.put("fluid_mB",outputFluid);trace.add(event);
            }
            if(stale&&!removed&&!queue.isEmpty()){place(b,1,-2,air,0);place(b,2,-2,air,0);removed=true;}
            if(!b.allowed){firstStop=(int)b.timer;break;}
        }
        int remaining=0;for(int x=1;x<=2;x++)if(b.block(b.x+x,b.y-2,b.z)==oil)remaining++;
        boolean nativeMode=mode.equals("off")||mode.equals("disabled")||mode.equals("gtechoff");
        if(manual){check(!b.allowed&&b.spent==0,"Manual stop bypassed");}
        else if(stale){check(removed&&firstStop>220&&firstStop<=420&&b.spent==0,"Failed rescan loops or consumes missing oil: "+trace);}
        else if(empty){check(firstStop>0&&b.spent==0,"Exhausted pump did not stop");}
        else if(baseline||nativeMode){check(firstStop>0&&remaining==2&&outputFluid==1000,"Premature stop not reproduced: "+trace);}
        else {check(remaining==0&&outputFluid==3000,"Pump stopped with recoverable oil: "+trace);check(firstStop>0,"Empty pump never stopped");}
        Map<String,Object> r=new LinkedHashMap<String,Object>();r.put("speed",speed);r.put("mode",mode);r.put("first_stop_tick",firstStop);r.put("remaining_oil_sources",remaining);r.put("output_mB",outputFluid);r.put("EU",b.spent);r.put("trace",trace);return r;
    }
    public static void run(String output) throws Exception {
        Map<String,Object> report=new LinkedHashMap<String,Object>();
        Map<Field,Object> saved=new LinkedHashMap<Field,Object>();
        Class<?> cfg=c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        for(String name:new String[]{"enabled","gregTech","pumping","multiplier"}){Field f=cfg.getField(name);saved.put(f,f.get(null));}
        try {
            count=fld(c("net.minecraft.item.ItemStack"),"stackSize","field_77994_a");
            fixture=500;
            boolean baseline=output.contains("baseline");report.put("baseline",baseline);
            List<Object> cases=new ArrayList<Object>();report.put("cases",cases);
            for(int speed:new int[]{1,5})cases.add(scenario(speed,"normal",baseline));
            for(String mode:new String[]{"off","disabled","gtechoff","exhausted","manual"})cases.add(scenario(5,mode,baseline));
            if(!baseline)cases.add(scenario(5,"stale",false));
            report.put("status","passed");
        } catch(Throwable e){e.printStackTrace();report.put("status","failed");report.put("error",e.toString());}
        finally {for(Map.Entry<Field,Object> e:saved.entrySet())e.getKey().set(null,e.getValue());}
        Object gson=c("com.google.gson.Gson").newInstance();Files.write(Paths.get(output),((String)gson.getClass().getMethod("toJson",Object.class).invoke(gson,report)).getBytes("UTF-8"));
    }
}
