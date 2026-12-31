package org.diclair.ime;

import android.app.job.*;
import android.content.*;
import java.util.concurrent.*;

public final class JournalJob extends JobService {
  static final int ID=5052;
  private Future<?> active;
  static boolean configure(Context c,boolean on){
    JobScheduler jobs=c.getSystemService(JobScheduler.class);
    if(!on){jobs.cancel(ID);return true;}
    JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,JournalJob.class))
        .setPersisted(true).setPeriodic(TimeUnit.DAYS.toMillis(1)).build();
    try{return jobs.schedule(job)==JobScheduler.RESULT_SUCCESS;}catch(RuntimeException e){return false;}
  }
  @Override public boolean onStartJob(JobParameters args){
    Journal j=Journal.get(this);
    if(!j.options.getBoolean("daily",false))return false;
    String dest=j.options.getString("dest",Journal.USB);
    active=Journal.IO.submit(()->{
      boolean retry=false;
      try{j.export(dest,false,true);}
      catch(Exception e){j.options.edit().putBoolean("export_error",true).apply();retry=true;}
      if(!Thread.currentThread().isInterrupted())jobFinished(args,retry);
    });
    return true;
  }
  @Override public boolean onStopJob(JobParameters args){
    if(active!=null)active.cancel(true);
    return Journal.prefs(this).getBoolean("daily",false);
  }
}
