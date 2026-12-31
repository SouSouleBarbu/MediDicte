package org.diclair.ime;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.InputConnection;
import android.widget.*;
import java.util.*;
import java.text.SimpleDateFormat;
import static org.diclair.ime.Ui.*;
import static android.view.ViewGroup.LayoutParams.*;

/** A sibling of the key grid. Uses its height and the same navigation insets. */
final class ClipPanel extends LinearLayout {
  static final int PAGE=12;
  private final DictationService service;
  private final Azerty board;
  private final ClipHistory history;
  private final LinearLayout body;
  private final ScrollView scroller;
  private final Button empty;
  private final TextView subtitle;
  private InputConnection owner;
  private int generation,offset;
  private boolean confirm,busy;
  private final SimpleDateFormat date=new SimpleDateFormat("dd/MM/yyyy  ·  HH:mm",Locale.FRANCE);

  ClipPanel(DictationService context,Azerty board,ClipHistory history){
    super(context);
    this.service=context;this.board=board;this.history=history;
    setFilterTouchesWhenObscured(true);
    setVisibility(GONE);setOrientation(VERTICAL);setBackgroundColor(board.paper);
    setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
    setSaveFromParentEnabled(false);
    pad(this,9,3);
    LinearLayout header=row(context);
    Button back=button("ABC",true,v->service.closeHistory());
    back.setContentDescription("Revenir au clavier");
    header.addView(back,dp(context,58),dp(context,42));space(header,9);
    LinearLayout title=col(context);
    TextView name=label(context,"Presse-papiers",17,board.ink,true);
    name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);
    title.addView(name);
    subtitle=label(context,"",12,board.muted,false);
    subtitle.setSingleLine();subtitle.setEllipsize(TextUtils.TruncateAt.END);
    title.addView(subtitle);
    flex(header,title,WRAP_CONTENT,1);
    empty=button("Vider",false,v->ask(null));
    header.addView(empty,dp(context,65),dp(context,42));
    full(this,header,51);
    scroller=new ScrollView(context);
    body=col(context);
    scroller.addView(body,MATCH_PARENT,WRAP_CONTENT);
    addView(scroller,new LayoutParams(MATCH_PARENT,0,1));
  }
  private Button button(String text,boolean active,OnClickListener tap){
    Button b=btn(getContext(),text,false,tap);
    pad(b,6,2);b.setTextSize(14);
    tint(b,active?board.accent:board.extra,active?board.paper:board.ink);
    return b;
  }
  @Override protected void onMeasure(int ws,int hs){
    int w=MeasureSpec.getSize(ws);
    float d=getResources().getDisplayMetrics().density;
    int h=ImeEdges.boardHeight(Math.min(w/1080f,d/2.625f),d,
        getResources().getDisplayMetrics().heightPixels,board.navigationHeight);
    super.onMeasure(ws,MeasureSpec.makeMeasureSpec(resolveSize(h,hs),MeasureSpec.EXACTLY));
  }
  boolean showing(){return getVisibility()==VISIBLE;}
  void open(InputConnection ic){
    owner=ic;offset=0;setVisibility(VISIBLE);
    history.changed=()->{if(!confirm&&!busy){offset=0;reload();}};
    reload();
  }
  void hidePanel(){
    generation++;owner=null;busy=confirm=false;
    history.changed=null;body.removeAllViews();setVisibility(GONE);
  }
  private boolean current(){
    return owner!=null&&showing()&&owner==service.typingConnection();
  }
  private void resetBody(){
    body.removeAllViews();scroller.scrollTo(0,0);
    empty.setVisibility(INVISIBLE);
    subtitle.setText(history.enabled()?"Sur cet appareil":"Historique désactivé");
  }
  private void message(String text,boolean strong){
    TextView t=label(getContext(),text,strong?16:14,strong?board.ink:board.muted,strong);
    pad(t,8,7);body.addView(t,MATCH_PARENT,WRAP_CONTENT);
  }
  private void reload(){
    if(!current()){service.closeHistory();return;}
    int token=++generation;
    busy=false;confirm=false;resetBody();
    message("Chargement…",false);
    history.page(offset,PAGE+1,items->{
      if(token!=generation||!current())return;
      resetBody();
      if(items==null){message("Impossible de lire les copies chiffrées. Réessaie après déverrouillage.",false);return;}
      if(items.isEmpty()&&offset>0){offset=Math.max(0,offset-PAGE);reload();return;}
      if(!history.enabled()){
        message("Conserver mes prochaines copies",true);
        message("Les textes copiés seront chiffrés sur ce téléphone jusqu’à suppression manuelle, même après fermeture du clavier. Les copies signalées comme sensibles sont ignorées.",false);
        full(body,button("Activer l’historique",true,v->{
          if(current()){history.enable();reload();}
        }),44);
        space(body,5);
      }
      if(history.captureFailed)message("Une copie n’a pas pu être enregistrée.",false);
      if(!items.isEmpty()){
        empty.setVisibility(VISIBLE);
        for(int i=0;i<Math.min(items.size(),PAGE);i++)entry(items.get(i));
        if(offset>0||items.size()>PAGE){
          LinearLayout nav=row(getContext());
          if(offset>0)flex(nav,button("Plus récents",false,v->{offset=Math.max(0,offset-PAGE);reload();}),44,1);
          if(offset>0&&items.size()>PAGE)space(nav,8);
          if(items.size()>PAGE)flex(nav,button("Plus anciens",false,v->{offset+=PAGE;reload();}),44,1);
          body.addView(nav);
        }
      }else if(history.enabled()){
        message("Aucune copie enregistrée",true);
        message("Copie du texte, puis touche-le ici pour le coller. Il restera disponible jusqu’à sa suppression.",false);
      }
      if(offset==0)message("Appui long sur l’icône du presse-papiers pour coller la dernière copie Android.",false);
    });
  }
  private void entry(ClipStore.Item item){
    Context c=getContext();
    LinearLayout card=row(c);card.setBackground(bg(c,board.key,14));
    LinearLayout text=col(c);pad(text,12,10);
    text.setClickable(true);
    text.setOnClickListener(v->{
      if(!current()||confirm||busy||v.getParent()!=card||card.getParent()!=body)return;
      if(service.pasteHistory(owner,item.text))service.closeHistory();
      else subtitle.setText("Collage refusé");
    });
    text.addView(label(c,date.format(new Date(item.time)),11,board.muted,false));
    space(text,3);
    // Keep huge clips out of TextView layout. Paste always uses the complete original.
    int n=Math.min(320,item.text.length());
    if(n>0&&Character.isHighSurrogate(item.text.charAt(n-1)))n--;
    String preview=n<item.text.length()?item.text.substring(0,n)+"…":item.text;
    TextView content=label(c,preview,15,board.ink,false);
    content.setMaxLines(3);content.setEllipsize(TextUtils.TruncateAt.END);
    text.addView(content);text.setContentDescription("Coller "+preview);
    flex(card,text,WRAP_CONTENT,1);
    ImageButton remove=new ImageButton(c);
    remove.setImageResource(android.R.drawable.ic_menu_delete);
    remove.setColorFilter(board.muted);
    remove.setBackgroundColor(Color.TRANSPARENT);remove.setContentDescription("Supprimer cette copie");
    remove.setOnClickListener(v->{if(card.getParent()==body)ask(item);});
    card.addView(remove,dp(c,48),dp(c,48));
    body.addView(card,MATCH_PARENT,WRAP_CONTENT);space(body,6);
  }
  private void ask(ClipStore.Item item){
    if(!current()||busy)return;
    confirm=true;int token=++generation;resetBody();
    message(item==null?"Vider tout l’historique ?":"Supprimer cette copie ?",true);
    message("La copie courante d’Android ne sera pas modifiée.",false);
    LinearLayout actions=row(getContext());
    flex(actions,button("Annuler",false,v->{if(!busy)reload();}),46,1);
    space(actions,8);
    Button yes=button("Supprimer",true,v->{
      if(!current()||busy||generation!=token)return;
      busy=true;
      if(item==null)history.clear(ok->done(token,ok));
      else history.remove(item.id,ok->done(token,ok));
    });
    tint(yes,RED,Color.WHITE);
    flex(actions,yes,46,1);body.addView(actions);
  }
  private void done(int token,boolean ok){
    if(token!=generation||!current())return;
    if(ok){reload();return;}
    busy=false;confirm=false;resetBody();message("La suppression a échoué. Les copies sont conservées.",true);
    full(body,button("Revenir à la liste",false,v->reload()),44);
  }
}
