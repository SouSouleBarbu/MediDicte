package org.diclair.ime;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.OverScroller;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.Map;

/** One continuous emoji list with fixed navigation. Only visible rows are drawn. */
final class EmojiPanel {
  private static final int TOP=110, BOTTOM=784, KEYS=410;
  private static final String RECENT="emojiRecent";
  // Check the installed typeface once, off the UI thread, not while scrolling.
  private static final class FontIndex {
    final String[][] categories=new String[EmojiCatalog.size()][];
    final Set<String> supported=new HashSet<>();
    FontIndex(){
      Paint font=new Paint(Paint.ANTI_ALIAS_FLAG);
      font.setTextSize(75);
      for(int s=0;s<categories.length;s++){
        ArrayList<String> keep=new ArrayList<>();
        for(String glyph:EmojiCatalog.entries(s)){
          if(font.hasGlyph(glyph)){supported.add(glyph);keep.add(glyph);}
        }
        categories[s]=keep.toArray(new String[0]);
      }
    }
    String[] find(String query){
      ArrayList<String> found=new ArrayList<>();
      for(String glyph:EmojiSearch.find(query))if(supported.contains(glyph))found.add(glyph);
      return found.toArray(new String[0]);
    }
  }
  private static final CompletableFuture<FontIndex> FONTS=CompletableFuture.supplyAsync(FontIndex::new);
  private final Azerty board;
  private final OverScroller scroller;
  private final int minimumSpeed,maximumSpeed;
  private boolean personal,search,editing,tracking,inList,drag,ignoreTap,repeating;
  private EmojiGrid grid;
  private String[] recent;
  private String query="",pressed="";
  private float x0,y0,left,step;
  private int origin;
  private final LinkedHashMap<String,RectF> buttons=new LinkedHashMap<>();
  private final LinkedHashMap<String,RectF> tones=new LinkedHashMap<>();
  private final RectF rect=new RectF();
  private RectF popup;
  private String hover="";
  private VelocityTracker velocity;

  EmojiPanel(Azerty board){
    this.board=board;
    scroller=new OverScroller(board.getContext());
    ViewConfiguration config=ViewConfiguration.get(board.getContext());
    minimumSpeed=config.getScaledMinimumFlingVelocity();
    maximumSpeed=config.getScaledMaximumFlingVelocity();
  }

  void start(boolean canLearn){
    cancel();
    personal=canLearn;
    grid=null;recent=null;query="";buttons.clear();
  }

  void open(){
    cancel();
    recent=personal?EmojiPalette.recent(board.prefs.getString(RECENT,""),null):EmojiPalette.initial();
    home();
  }

  void committed(String glyph){
    if(!personal||board.privateMode||!EmojiCatalog.contains(glyph))return;
    // Leave the visible list stable until it is reopened, including after a category jump.
    String saved=board.prefs.getString(RECENT,"");
    String updated=String.join(" ",EmojiPalette.recent(saved,glyph));
    if(!updated.equals(saved))board.prefs.edit().putString(RECENT,updated).apply();
  }

  private void home(){
    query="";search=editing=false;
    String[][] rows=new String[1+EmojiCatalog.size()][];
    rows[0]=recent;
    System.arraycopy(FONTS.join().categories,0,rows,1,rows.length-1);
    grid=new EmojiGrid(rows,BOTTOM-TOP,true);
    arrange();
  }

  private void results(String next){
    query=next;search=editing=true;
    String[] rows=query.trim().isEmpty()?recent:FONTS.join().find(query);
    grid=new EmojiGrid(new String[][]{rows},KEYS-TOP,false);
    arrange();
  }

  int offset(){return grid==null?0:grid.offset();}
  private int bottom(){return editing?KEYS:BOTTOM;}
  private void button(String value,float x,float y,float end,float lower){
    buttons.put(value,new RectF(x,y,end,lower));
  }

  void arrange(){
    if(grid==null)return;
    buttons.clear();
    left=Math.max(14,board.edge);
    float right=1080-left,span=right-left;
    step=span/EmojiGrid.COLS;
    if(!search){
      float tab=span/11;
      button("search",left,0,left+tab,TOP);
      for(int i=0;i<10;i++)button("section:"+i,left+tab*(i+1),0,left+tab*(i+2),TOP);
    }else{
      button("back",left,0,left+115,TOP);
      button("query",left+115,0,right-115,TOP);
      button("clear",right-115,0,right,TOP);
    }
    if(editing){
      float w=span/10,h=(BOTTOM-KEYS)/3f;
      for(int row=0;row<3;row++){
        String letters=row==0?"azertyuiop":row==1?"qsdfghjklm":"wxcvbn";
        for(int i=0;i<letters.length();i++){
          float x=left+(i+(row==2?2:0))*w;
          button("key:"+letters.charAt(i),x,KEYS+row*h,x+w,KEYS+(row+1)*h);
        }
      }
      button("back2",left,KEYS+2*h,left+2*w,BOTTOM);
      button("del",right-2*w,KEYS+2*h,right,BOTTOM);
      button("ABC",left,BOTTOM,left+span*.23f,910);
      button("space",left+span*.23f,BOTTOM,right-span*.23f,910);
      button("done",right-span*.23f,BOTTOM,right,910);
    }else{
      String[] tokens={"ABC","?123","space","del","return"};
      float[] ends={0,.17f,.33f,.68f,.84f,1};
      for(int i=0;i<tokens.length;i++)
        button(tokens[i],left+span*ends[i],BOTTOM,left+span*ends[i+1],910);
    }
  }

  private String at(Map<String,RectF> items,float x,float y){
    for(Map.Entry<String,RectF> entry:items.entrySet())if(entry.getValue().contains(x,y))return entry.getKey();
    return "";
  }

  String hit(float x,float y){
    if(grid==null||board.mode!=3)return "";
    if(popup!=null)return at(tones,x,y);
    if(y>=TOP&&y<bottom()){
      if(x<left||x>=1080-left)return "";
      return grid.get((int)((x-left)/step),(int)(y-TOP));
    }
    return at(buttons,x,y);
  }

  RectF bounds(String token){
    if(grid==null||board.mode!=3)return null;
    if(popup!=null)return tones.get(token);
    if(buttons.containsKey(token))return buttons.get(token);
    for(int s=grid.sectionAt(offset());s<grid.cells.length&&grid.top[s]-offset()<bottom()-TOP;s++){
      int first=Math.max(0,(offset()-grid.top[s]-grid.heading)/EmojiGrid.ROW)*EmojiGrid.COLS;
      for(int i=first;i<grid.cells[s].length;i++){
        float y=TOP+grid.cellTop(s,i);
        if(y>=bottom())break;
        if(!grid.cells[s][i].equals(token)||y+EmojiGrid.ROW<=TOP)continue;
        float x=left+i%EmojiGrid.COLS*step;
        return new RectF(x,Math.max(TOP,y),x+step,Math.min(bottom(),y+EmojiGrid.ROW));
      }
    }
    return null;
  }

  private void choose(String code){
    if(code.isEmpty())return;
    board.feedback();
    if(code.startsWith("section:")){
      if(code.equals("section:0"))open();
      else grid.section(Integer.parseInt(code.substring(8)));
    }else if(code.startsWith("key:")){
      if(query.length()<40)results(query+code.substring(4));
    }else switch(code){
      case "search":results("");break;
      case "back":case "back2":home();break;
      case "query":editing=true;grid.resize(KEYS-TOP);arrange();break;
      case "clear":results("");break;
      case "done":editing=false;grid.resize(BOTTOM-TOP);arrange();break;
      case "space":
        if(editing){
          if(!query.isEmpty()&&!query.endsWith(" ")&&query.length()<40)results(query+" ");
        }else board.host.action(" ");
        break;
      case "del":erase();break;
      case "ABC":case "?123":
        start(personal);board.tap(code);break;
      case "return":board.tap(code);break;
      default:
        if(EmojiCatalog.contains(code))board.host.action(code);
    }
    board.invalidate();
  }

  private void erase(){
    if(editing){
      if(!query.isEmpty())results(query.substring(0,query.length()-1));
    }else board.host.action("del");
  }

  private final Runnable hold=new Runnable(){
    @Override public void run(){
      if(!tracking||drag||ignoreTap||popup!=null||board.mode!=3)return;
      if("del".equals(pressed)){
        repeating=true;erase();
        if(tracking&&repeating&&(!editing||!query.isEmpty()))board.postDelayed(this,65);
      }else if(inList&&!pressed.isEmpty()){
        ArrayList<String> available=new ArrayList<>();
        for(String glyph:EmojiCatalog.variants(pressed))if(board.letters.hasGlyph(glyph))available.add(glyph);
        if(available.isEmpty())return;
        String[] shades=available.toArray(new String[0]);
        float w=Math.min(128,(1080-2*left-28)/6),h=104;
        int rows=(shades.length+4)/5;
        float x=Math.max(left+14,Math.min(1080-left-14-6*w,x0-3*w));
        float y=y0-rows*h-76;
        if(y<TOP)y=Math.min(902-rows*h-14,y0+74);
        popup=new RectF(x-14,y-14,x+6*w+14,y+rows*h+14);
        tones.clear();
        tones.put(EmojiCatalog.base(pressed),new RectF(x,y,x+w,y+rows*h));
        for(int i=0;i<shades.length;i++){
          float l=x+(1+i%5)*w,t=y+(i/5)*h;
          tones.put(shades[i],new RectF(l,t,l+w,t+h));
        }
        board.feedback();board.invalidate();
      }
    }
  };

  private void resetPointer(){
    board.removeCallbacks(hold);
    if(velocity!=null){velocity.recycle();velocity=null;}
    pressed=hover="";
    tracking=drag=inList=ignoreTap=repeating=false;
  }
  void cancel(){
    resetPointer();
    scroller.forceFinished(true);
    tones.clear();popup=null;
  }

  void advance(){
    if(grid!=null&&scroller.computeScrollOffset()){
      grid.move(scroller.getCurrY());board.postInvalidateOnAnimation();
    }
  }

  boolean touch(MotionEvent e,float x,float y){
    int action=e.getActionMasked();
    if(grid==null||action==MotionEvent.ACTION_CANCEL||e.getPointerCount()!=1){
      cancel();board.invalidate();return true;
    }
    if(action==MotionEvent.ACTION_DOWN){
      resetPointer();
      tracking=true;x0=x;y0=y;origin=offset();
      inList=popup==null&&y>=TOP&&y<bottom();
      ignoreTap=inList&&!scroller.isFinished();
      scroller.forceFinished(true);
      pressed=hit(x,y);
      if(popup!=null){
        if(pressed.isEmpty()){cancel();board.invalidate();return true;}
        hover=pressed;
      }else if(inList){
        velocity=VelocityTracker.obtain();velocity.addMovement(e);
        if(!ignoreTap&&!pressed.isEmpty())board.postDelayed(hold,Azerty.HOLD_MS);
      }else if("del".equals(pressed))board.postDelayed(hold,Azerty.DELETE_HOLD_MS);
      board.invalidate();return true;
    }
    if(!tracking)return true;
    boolean up=action==MotionEvent.ACTION_UP;
    if(!up&&action!=MotionEvent.ACTION_MOVE){cancel();return true;}
    double distance=Math.hypot((x-x0)*board.sx,(y-y0)*board.sy);
    // A batched UP can be delivered before the long-press callback.
    if(up&&popup==null&&inList&&!drag&&!ignoreTap&&distance<=board.pasteSlop
        &&e.getEventTime()-e.getDownTime()>=Azerty.HOLD_MS)hold.run();
    if(popup!=null){
      if(inList&&distance<=board.pasteSlop){
        if(up)resetPointer();
        return true;
      }
      hover=hit(x,y);
      if(up){String selected=hover;cancel();choose(selected);}
      board.invalidate();return true;
    }
    if(velocity!=null)velocity.addMovement(e);
    if(!drag&&distance>board.pasteSlop){
      board.removeCallbacks(hold);
      drag=true;pressed="";
      if(!inList)ignoreTap=true;
    }
    if(drag&&inList){
      grid.move(origin+Math.round(y0-y));
      if(up){
        velocity.computeCurrentVelocity(1000,maximumSpeed);
        float speed=-velocity.getYVelocity();
        if(Math.abs(speed)>=minimumSpeed){
          scroller.fling(0,offset(),0,Math.round(speed/board.sy),0,0,0,grid.limit());
          board.postInvalidateOnAnimation();
        }
      }
    }
    if(up){
      String tapped=!ignoreTap&&!repeating&&!drag&&pressed.equals(hit(x,y))?pressed:"";
      resetPointer();choose(tapped);
    }
    board.invalidate();return true;
  }

  private void shape(Canvas c,float x,float y,float end,float lower,float radius,int color){
    rect.set(x,y,end,lower);
    c.drawRoundRect(rect, radius*board.glyphRatio,radius,fill(color));
  }
  private Paint fill(int color){
    Paint p=board.p;p.setColor(color);p.setStyle(Paint.Style.FILL);return p;
  }
  private void disk(Canvas c,float x,float y,float radius,int color){
    float wide=radius*board.glyphRatio;
    c.drawOval(x-wide,y-radius,x+wide,y+radius,fill(color));
  }
  private void label(Canvas c,String name,float x,float y,float width,boolean bold){
    Paint p=board.letters;
    c.save();c.clipRect(x,y-33,x+width,y+33);
    // Align section titles and the query to the left even on a wide keyboard.
    p.setTextAlign(Paint.Align.LEFT);
    board.text(c,name,x,y,36,board.muted,Math.max(1,width-2),bold);
    p.setTextAlign(Paint.Align.CENTER);c.restore();
  }

  private void categoryIcon(Canvas c,int section,float x,float y,int fg){
    if(section==1){board.icon(c,"smile",x,y,fg);return;}
    c.save();c.translate(x,y);c.scale(board.glyphRatio,1);
    Paint p=board.p;
    board.stroke(fg,4.8f);
    switch(section){
      case 0:
        c.drawCircle(0,0,23,p);board.lines(c,0,-13,0,1,11,8);break;
      case 2:
        c.drawCircle(0,-17,7,fill(fg));board.stroke(fg,6);
        board.lines(c,-22,-9,-10,-3,10,-3,22,-9);
        board.lines(c,0,-2,0,8,-11,24);board.lines(c,0,8,11,24);break;
      case 3:
        fill(fg);
        for(int i=0;i<4;i++){
          float dx=(i-1.5f)*13,dy=i==0||i==3?-4:-16;
          c.drawOval(dx-5.3f,dy-7.5f,dx+5.3f,dy+7.5f,p);
        }
        Path paw=new Path();paw.moveTo(0,-2);paw.cubicTo(12,-2,28,25,11,22);
        paw.quadTo(0,18,-11,22);paw.cubicTo(-28,25,-12,-2,0,-2);c.drawPath(paw,p);break;
      case 4:
        c.drawRoundRect(-21,-10,13,16,6,6,p);
        c.drawArc(6,-8,26,10,-90,180,false,p);board.lines(c,-24,24,17,24);
        for(int i=-12;i<=4;i+=8)board.lines(c,i,-18,i,-23);
        break;
      case 5:
        c.drawRoundRect(-23,-4,23,17,6,6,p);board.lines(c,-21,-4,-15,-19,15,-19,21,-4);
        board.lines(c,-17,17,-17,23);board.lines(c,17,17,17,23);
        c.drawCircle(-13,6,3,fill(fg));c.drawCircle(13,6,3,p);break;
      case 6:
        c.drawCircle(0,0,23,p);c.rotate(22);p.setStrokeWidth(3.8f);
        board.lines(c,-22,0,22,0);board.lines(c,0,22,0,-22);
        Path seams=new Path();seams.moveTo(-16,-16);seams.quadTo(-1,0,-16,16);
        seams.moveTo(16,-16);seams.quadTo(1,0,16,16);c.drawPath(seams,p);break;
      case 7:
        c.drawArc(-17,-24,17,10,135,270,false,p);board.lines(c,-12,5,-8,13,8,13,12,5);
        board.lines(c,-6,22,6,22);break;
      case 8:
        Path heart=new Path();heart.moveTo(0,22);heart.cubicTo(-42,-6,-17,-32,0,-13);
        heart.cubicTo(17,-32,42,-6,0,22);c.drawPath(heart,p);break;
      case 9:
        board.lines(c,-18,24,-18,-21,-2,-21,2,-15,21,-15,21,8,3,8,-2,2,-18,2);break;
    }
    c.restore();
  }

  private void drawButton(Canvas c,String token,RectF r){
    float x=r.centerX(),y=r.centerY();
    boolean down=token.equals(pressed)&&!ignoreTap;
    if(r.top==0){
      if(token.startsWith("section:")){
        int n=token.charAt(8)-'0';
        boolean active=grid.sectionAt(offset()+1)==n;
        if(active||down)disk(c,x,y,Math.min(42,r.width()*.48f),down?board.glow:board.extra);
        categoryIcon(c,n,x,y,active?board.accent:board.muted);
      }else if(token.equals("query")){
        shape(c,r.left,10,r.right+104,100,45,board.key);
        String shown=query.isEmpty()?"Rechercher un emoji":query;
        if(shown.length()>33)shown="…"+shown.substring(shown.length()-32);
        if(editing&&!query.isEmpty())shown+="│";
        label(c,shown,r.left+30,y,r.width()-45,false);
      }else{
        if(!token.equals("clear")||down)disk(c,x,y,42,down?board.glow:board.key);
        c.save();c.translate(x,y);c.scale(board.glyphRatio,1);board.stroke(board.accent,5);
        if(token.equals("search")){
          c.drawCircle(-5,-5,16,board.p);board.lines(c,7,7,21,21);
        }else if(token.equals("back")){
          board.lines(c,19,0,-20,0,-4,-16);board.lines(c,-20,0,-4,16);
        }else if(!query.isEmpty()){
          board.lines(c,-14,-14,14,14);board.lines(c,-14,14,14,-14);
        }
        c.restore();
      }
      return;
    }
    boolean key=token.startsWith("key:"),primary=token.equals("return")||token.equals("done");
    boolean light=key||token.equals("space");
    int bg=down?board.glow:primary?board.accent:light?board.key:board.extra;
    int fg=down?board.ink:primary?board.paper:light?board.ink:board.accent;
    shape(c,r.left+7,r.top+9,r.right-7,r.bottom-9,key?18:48,bg);
    if(token.equals("del")||token.equals("return"))board.icon(c,token,x,y,fg);
    else{
      String text=key?token.substring(4):switch(token){
        case "space"->"Espace";case "back2"->"Retour";case "done"->"OK";default->token;};
      board.text(c,text,x,y,key?56:token.equals("space")?34:41,fg,r.width()-34,!light);
    }
  }

  private void drawRows(Canvas c){
    int scroll=offset(),first=grid.sectionAt(scroll),height=bottom()-TOP;
    c.save();c.clipRect(0,TOP,1080,bottom());
    if(search&&grid.cells[0].length==0)
      board.text(c,"Aucun emoji trouvé",540,TOP+height*.5f,38,board.muted,945,false);
    for(int s=first;s<grid.cells.length&&grid.top[s]<scroll+height;s++){
      int y=TOP+grid.top[s]-scroll;
      if(!search&&y+grid.heading>TOP)label(c,s==0?"Récents":EmojiCatalog.name(s-1),left+14,y+38,960,true);
      int index=Math.max(0,(scroll-grid.top[s]-grid.heading)/EmojiGrid.ROW)*EmojiGrid.COLS;
      String[] cells=grid.cells[s];
      for(int i=index;i<cells.length;i++){
        float t=TOP+grid.cellTop(s,i);
        if(t>=bottom())break;
        float x=left+(i%EmojiGrid.COLS+.5f)*step,cy=t+EmojiGrid.ROW*.5f;
        String glyph=cells[i];
        if(!ignoreTap&&glyph.equals(pressed)&&Math.abs(cy-y0)<=EmojiGrid.ROW/2f)disk(c,x,cy,51,board.glow);
        board.text(c,glyph,x,cy,75,board.ink,step-12,false);
      }
    }
    if(grid.limit()>0&&(drag||!scroller.isFinished())){
      float size=Math.max(48,height*(float)height/(height+grid.limit()));
      float start=TOP+(height-size)*scroll/grid.limit();
      shape(c,1069,start,1076,start+size,4,board.accent);
    }
    c.restore();
  }

  void draw(Canvas c){
    if(grid==null)return;
    drawRows(c);
    shape(c,left,TOP-2,1080-left,TOP,1,board.line);
    shape(c,left,bottom(),1080-left,bottom()+2,1,board.line);
    for(Map.Entry<String,RectF> item:buttons.entrySet())drawButton(c,item.getKey(),item.getValue());
    if(popup==null)return;
    c.drawColor(0x4108121a);
    shape(c,popup.left,popup.top,popup.right,popup.bottom,38,board.key);
    for(Map.Entry<String,RectF> item:tones.entrySet()){
      RectF r=item.getValue();float x=r.centerX(),y=r.centerY();
      if(item.getKey().equals(hover))disk(c,x,y,49,board.glow);
      board.text(c,item.getKey(),x,y,68,board.ink,r.width()-14,false);
    }
  }
}
