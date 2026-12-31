package org.diclair.ime;

import android.content.Context;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;

/** Shared container for the AZERTY keyboard and the voice panel.
 * Android can draw the IME switcher and collapse buttons inside our window.
 * Their touch strip can be taller than the navigation pill reported to apps. */
final class ImeLayout extends LinearLayout {
  private final int[] location=new int[2];
  private final Azerty board;
  ImeLayout(Context c,View voice,Azerty board){
    super(c);
    this.board=board;
    setOrientation(VERTICAL);
    addView(voice,LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);
    addView(board,LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);
  }
  @Override protected void onAttachedToWindow(){
    super.onAttachedToWindow();
    requestApplyInsets();
  }
  @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
    WindowInsets root=getRootWindowInsets();
    reserve(root==null?insets:root);
    return insets;
  }
  @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
    super.onLayout(changed,l,t,r,b);
    // Also cover consumed child insets, orientation changes and IME reattachments.
    WindowInsets root=getRootWindowInsets();
    if(root!=null)reserve(root);
  }
  @SuppressWarnings("deprecation")
  private void reserve(WindowInsets root) {
    Insets nav,mandatory;
    if(Build.VERSION.SDK_INT>=30){
      nav=root.getInsets(WindowInsets.Type.navigationBars());
      mandatory=root.getInsets(WindowInsets.Type.mandatorySystemGestures());
    }else{
      nav=root.getSystemWindowInsets();
      mandatory=root.getMandatorySystemGestureInsets();
    }
    android.view.DisplayCutout cut=root.getDisplayCutout();
    int bottom=ImeEdges.bottom(nav.bottom,mandatory.bottom,cut==null?0:cut.getSafeInsetBottom());
    int left=Math.max(nav.left,cut==null?0:cut.getSafeInsetLeft());
    int right=Math.max(nav.right,cut==null?0:cut.getSafeInsetRight());
    // The IME window itself may already exclude a cutout or a navigation bar.
    // Count only the part still overlapping this container, ignoring its own padding.
    View decor=getRootView();
    if(isLaidOut() && decor.getWidth()>0 && decor.getHeight()>0){
      getLocationInWindow(location);
      left=ImeEdges.remaining(left,location[0]);
      right=ImeEdges.remaining(right,decor.getWidth()-location[0]-getWidth());
      bottom=ImeEdges.remaining(bottom,decor.getHeight()-location[1]-getHeight());
    }
    if(bottom!=getPaddingBottom()||left!=getPaddingLeft()||right!=getPaddingRight()){
      if(board.navigationHeight!=bottom){
        board.navigationHeight=bottom;
        for(int i=1;i<getChildCount();i++)getChildAt(i).requestLayout();
      }
      setPadding(left,0,right,bottom);
    }
  }
}
