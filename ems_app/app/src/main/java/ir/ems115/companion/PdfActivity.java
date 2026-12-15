package ir.ems115.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class PdfActivity extends Activity {
    private PdfRenderer renderer;
    private ParcelFileDescriptor pfd;
    private int pageNo=1, protocolIndex=-1;
    private ImageView image;
    private TextView label;
    private Bitmap bitmap;
    private FrameLayout stage;
    private WebView replacementPage;
    private AlertDialog moreDialog;
    private boolean replacementLoaded=false;
    private String htmlAsset=null;
    private final Matrix imageMatrix=new Matrix();
    private float fitScale=1f, currentScale=1f, lastX, lastY;
    private ScaleGestureDetector scaleDetector;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        pageNo=getIntent().getIntExtra("page",1);
        protocolIndex=getIntent().getIntExtra("protocolIndex",-1);
        htmlAsset=getIntent().getStringExtra("htmlAsset");
        if(pageNo>=62 && !MainActivity.premiumAccess) {
            new AlertDialog.Builder(this).setMessage("این بخش ویژه اشتراک فعال کافه‌بازار است.")
                .setPositiveButton("باشه",(d,w)->finish()).setOnCancelListener(d->finish()).show();
            return;
        }
        build();
        if(htmlAsset!=null && !htmlAsset.isEmpty()) {
            image.setVisibility(View.GONE);
            replacementPage.setVisibility(View.VISIBLE);
            replacementPage.getSettings().setSupportZoom(true);
            replacementPage.getSettings().setBuiltInZoomControls(true);
            replacementPage.getSettings().setDisplayZoomControls(false);
            label.setText("پروتکل افزایش فشار خون");
            replacementPage.loadUrl("file:///android_asset/"+htmlAsset);
            return;
        }
        try {
            File f=new File(getCacheDir(),"protocols.pdf");
            // Always refresh the cached PDF from the APK assets. An older cached
            // copy can survive an app update and make later protocol links show
            // stale, shifted, or apparently blank pages.
            try(InputStream in=getAssets().open("protocols.pdf");
                FileOutputStream o=new FileOutputStream(f, false)) {
                byte[] buf=new byte[8192]; int n;
                while((n=in.read(buf))>0)o.write(buf,0,n);
                o.getFD().sync();
            }
            pfd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
            renderer=new PdfRenderer(pfd);
            if(renderer.getPageCount()!=119) {
                label.setText("تعداد صفحات فایل PDF معتبر نیست: "+renderer.getPageCount());
                renderer.close(); renderer=null; pfd.close(); pfd=null;
                return;
            }
            if(pageNo<1 || pageNo>renderer.getPageCount()) pageNo=1;
            stage.post(this::showPage);
        } catch(Exception e) {
            label.setText("باز کردن فایل اصلی ممکن نشد: "+e.getMessage());
        }
    }

    private Button button(String t) {
        Button b=new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextSize(13);
        b.setTextColor(Color.rgb(15,55,95));
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(220,235,249)));
        b.setPadding(12,8,12,8);
        return b;
    }

    private void build() {
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(237,244,251));
        root.setPadding(8,8,8,8);

        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(6,5,6,5);
        bar.setBackground(new android.graphics.drawable.GradientDrawable() {{
            setColor(Color.WHITE); setCornerRadius(28f);
        }});
        Button prev=button("❮");
        if(htmlAsset!=null) prev.setVisibility(View.GONE);
        prev.setOnClickListener(v->{if(pageNo>1){pageNo--;showPage();}});
        Button next=button("❯");
        if(htmlAsset!=null) next.setVisibility(View.GONE);
        next.setOnClickListener(v->{if(pageNo<119){
            if(pageNo+1>=62 && !MainActivity.premiumAccess){showLockedPageDialog();return;}
            pageNo++;showPage();
        }});
        label=new TextView(this);
        label.setTextColor(Color.rgb(15,55,95));
        label.setGravity(Gravity.CENTER);
        label.setTextSize(13); label.setTypeface(null, android.graphics.Typeface.BOLD);
        Button more=button("⋮ بیشتر");
        if(htmlAsset!=null) more.setVisibility(View.GONE);
        more.setAlpha(1f);
        more.setTextColor(Color.rgb(15,55,95));
        more.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(226,237,248)));
        more.setOnClickListener(v->showMoreMenu());
        if(htmlAsset!=null) {
            Button back=button("← بازگشت به فهرست");
            back.setOnClickListener(v->finish());
            bar.addView(back);
        }
        bar.addView(prev);
        bar.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(next);
        bar.addView(more);
        root.addView(bar);

        stage=new FrameLayout(this);
        stage.setBackground(new android.graphics.drawable.GradientDrawable() {{
            setColor(Color.WHITE); setCornerRadius(18f);
        }});
        stage.setElevation(3f);
        image=new ImageView(this);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        image.setBackgroundColor(Color.WHITE);
        image.setOnTouchListener(this::handleImageTouch);
        stage.addView(image,new FrameLayout.LayoutParams(-1,-1));

        replacementPage=new WebView(this);
        replacementPage.setBackgroundColor(Color.WHITE);
        WebSettings settings=replacementPage.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        replacementPage.setVisibility(View.GONE);
        stage.addView(replacementPage,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout.LayoutParams stageParams=new LinearLayout.LayoutParams(-1,0,1);
        stageParams.setMargins(0,10,0,0);
        root.addView(stage,stageParams);
        setContentView(root);
        scaleDetector=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector detector) {
                if(image.getVisibility()!=View.VISIBLE || bitmap==null)return false;
                float nextScale=Math.max(fitScale,Math.min(fitScale*5f,currentScale*detector.getScaleFactor()));
                float factor=nextScale/currentScale;
                currentScale=nextScale;
                imageMatrix.postScale(factor,factor,detector.getFocusX(),detector.getFocusY());
                clampImageMatrix();
                image.setImageMatrix(imageMatrix);
                return true;
            }
        });
    }

    private boolean handleImageTouch(View v, MotionEvent e) {
        if(scaleDetector!=null) scaleDetector.onTouchEvent(e);
        if(e.getPointerCount()==1 && e.getActionMasked()==MotionEvent.ACTION_DOWN) {
            lastX=e.getX(); lastY=e.getY();
        } else if(e.getPointerCount()==1 && e.getActionMasked()==MotionEvent.ACTION_MOVE
                && scaleDetector!=null && !scaleDetector.isInProgress() && currentScale>fitScale*1.001f) {
            float dx=e.getX()-lastX, dy=e.getY()-lastY;
            imageMatrix.postTranslate(dx,dy);
            lastX=e.getX(); lastY=e.getY();
            clampImageMatrix();
            image.setImageMatrix(imageMatrix);
        }
        return true;
    }

    private void resetImageZoom() {
        if(bitmap==null || stage==null || stage.getWidth()==0 || stage.getHeight()==0)return;
        fitScale=Math.min((float)stage.getWidth()/bitmap.getWidth(),(float)stage.getHeight()/bitmap.getHeight());
        currentScale=fitScale;
        imageMatrix.reset();
        imageMatrix.setScale(fitScale,fitScale);
        float x=(stage.getWidth()-bitmap.getWidth()*fitScale)/2f;
        float y=(stage.getHeight()-bitmap.getHeight()*fitScale)/2f;
        imageMatrix.postTranslate(x,y);
        image.setImageMatrix(imageMatrix);
    }

    private void clampImageMatrix() {
        if(bitmap==null || stage==null)return;
        float[] v=new float[9]; imageMatrix.getValues(v);
        float w=bitmap.getWidth()*v[Matrix.MSCALE_X];
        float h=bitmap.getHeight()*v[Matrix.MSCALE_Y];
        float x=v[Matrix.MTRANS_X], y=v[Matrix.MTRANS_Y];
        float minX=stage.getWidth()-w, minY=stage.getHeight()-h;
        if(w<=stage.getWidth()) x=(stage.getWidth()-w)/2f;
        else x=Math.max(minX,Math.min(0,x));
        if(h<=stage.getHeight()) y=(stage.getHeight()-h)/2f;
        else y=Math.max(minY,Math.min(0,y));
        v[Matrix.MTRANS_X]=x; v[Matrix.MTRANS_Y]=y;
        imageMatrix.setValues(v);
    }

    private void showLockedPageDialog() {
        new AlertDialog.Builder(this).setTitle("پروتکل ویژه")
            .setMessage("برای مشاهده این بخش، اشتراک فعال ۳۶۵ روزه کافه‌بازار لازم است.")
            .setPositiveButton("باشه",(d,w)->{if(pageNo>=62){pageNo=61;showPage();}}).show();
    }

    private void showJumpDialog() {
        EditText input=new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setHint("شماره صفحه از ۱ تا ۱۱۹");
        input.setText(String.valueOf(pageNo));
        new AlertDialog.Builder(this).setTitle("رفتن مستقیم به صفحه PDF").setView(input)
            .setNegativeButton("لغو",(d,w)->d.dismiss())
            .setPositiveButton("باز کردن",(d,w)->{
                try {
                    int p=Integer.parseInt(input.getText().toString().trim());
                    if(p>=1&&p<=119) {
                        if(p>=62 && !MainActivity.premiumAccess){showLockedPageDialog();return;}
                        pageNo=p;showPage();
                    } else new AlertDialog.Builder(this).setMessage("شماره صفحه باید بین ۱ تا ۱۱۹ باشد.").setPositiveButton("باشه",null).show();
                } catch(Exception e) {
                    new AlertDialog.Builder(this).setMessage("شماره صفحه معتبر نیست.").setPositiveButton("باشه",null).show();
                }
            }).show();
    }

    private void showPage() {
        try {
            replacementPage.setVisibility(View.GONE);
            image.setVisibility(View.VISIBLE);
            if(renderer==null)return;
            PdfRenderer.Page p=renderer.openPage(pageNo-1);
            int w=Math.max(1000,getResources().getDisplayMetrics().widthPixels*2);
            int h=Math.max(1,(int)(w*((float)p.getHeight()/p.getWidth())));
            Bitmap bm=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            bm.eraseColor(Color.WHITE);
            p.render(bm,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            p.close();
            image.setImageBitmap(bm);
            if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();
            bitmap=bm;
            label.setText("صفحه "+pageNo+" از ۱۱۹");
            resetImageZoom();
        } catch(Exception e) {
            label.setText("خطا در نمایش صفحه PDF");
        }
    }

    private int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private android.graphics.drawable.GradientDrawable rounded(int color, int strokeColor) {
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1),strokeColor);
        return d;
    }

    private TextView menuText(String value, int size, int color, boolean bold) {
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if(bold)t.setTypeface(null,android.graphics.Typeface.BOLD);
        return t;
    }

    private void addMoreAction(LinearLayout list, String icon, String title, String subtitle,
                               int accent, Runnable action) {
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13),dp(9),dp(13),dp(9));
        row.setBackground(rounded(Color.rgb(248,251,255),Color.rgb(222,233,245)));
        row.setElevation(dp(2));
        TextView symbol=menuText(icon,21,accent,true);
        symbol.setGravity(Gravity.CENTER);
        symbol.setBackground(rounded(Color.rgb(231,241,252),Color.rgb(215,230,246)));
        LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(46),dp(46));
        iconParams.setMargins(0,0,dp(12),0);
        row.addView(symbol,iconParams);
        LinearLayout labels=new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.addView(menuText(title,14,Color.rgb(19,48,79),true));
        TextView hint=menuText(subtitle,11,Color.rgb(105,126,149),false);
        LinearLayout.LayoutParams hintParams=new LinearLayout.LayoutParams(-1,-2);
        hintParams.topMargin=dp(3);
        labels.addView(hint,hintParams);
        row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        TextView arrow=menuText("‹",25,Color.rgb(104,139,174),true);
        row.addView(arrow,new LinearLayout.LayoutParams(dp(20),-2));
        LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);
        rowParams.bottomMargin=dp(8);
        list.addView(row,rowParams);
        row.setOnClickListener(v->action.run());
    }

    private void showMoreMenu() {
        if(protocolIndex<0) return;
        android.content.SharedPreferences prefs=getSharedPreferences("protocol_data",MODE_PRIVATE);
        boolean favorite=prefs.getBoolean("favorite_"+protocolIndex,false);
        boolean hasNote=!prefs.getString("note_"+protocolIndex,"").trim().isEmpty();

        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16),dp(14),dp(16),dp(10));
        panel.setBackground(rounded(Color.rgb(239,246,253),Color.rgb(210,226,243)));

        LinearLayout header=new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16),dp(13),dp(16),dp(13));
        header.setBackground(rounded(Color.rgb(18,65,112),Color.rgb(18,65,112)));
        TextView heading=menuText("ابزارهای پروتکل",18,Color.WHITE,true);
        TextView description=menuText("یادداشت، نشانه‌گذاری و دسترسی سریع",11,Color.rgb(218,234,250),false);
        header.addView(heading);
        LinearLayout.LayoutParams descParams=new LinearLayout.LayoutParams(-1,-2);
        descParams.topMargin=dp(4);
        header.addView(description,descParams);
        LinearLayout.LayoutParams headerParams=new LinearLayout.LayoutParams(-1,-2);
        headerParams.bottomMargin=dp(13);
        panel.addView(header,headerParams);

        addMoreAction(panel,"🟨","نشانه‌گذاری زرد","برای صفحه‌های مهم و نکات کلیدی",Color.rgb(208,151,22),()->{
            if(moreDialog!=null)moreDialog.dismiss(); saveMarker("yellow");
        });
        addMoreAction(panel,"🟥","نشانه‌گذاری قرمز","برای موارد فوری و نیازمند توجه",Color.rgb(208,65,70),()->{
            if(moreDialog!=null)moreDialog.dismiss(); saveMarker("red");
        });
        addMoreAction(panel,"🟩","نشانه‌گذاری سبز","برای مرور و مطالعه دوباره",Color.rgb(42,151,103),()->{
            if(moreDialog!=null)moreDialog.dismiss(); saveMarker("green");
        });
        addMoreAction(panel,"✕","حذف نشانه‌گذاری","پاک کردن علامت ثبت‌شده برای این پروتکل",Color.rgb(104,119,137),()->{
            if(moreDialog!=null)moreDialog.dismiss(); saveMarker("");
        });
        addMoreAction(panel,favorite?"★":"☆",favorite?"حذف از علاقه‌مندی‌ها":"افزودن به علاقه‌مندی‌ها",
            "ذخیره یا حذف این پروتکل از فهرست شخصی",Color.rgb(224,151,43),()->{
                if(moreDialog!=null)moreDialog.dismiss();
                boolean next=!prefs.getBoolean("favorite_"+protocolIndex,false);
                prefs.edit().putBoolean("favorite_"+protocolIndex,next).apply();
                new AlertDialog.Builder(this).setMessage(next?"به علاقه‌مندی‌ها افزوده شد.":"از علاقه‌مندی‌ها حذف شد.")
                    .setPositiveButton("باشه",null).show();
            });
        addMoreAction(panel,"✎",hasNote?"مشاهده / ویرایش یادداشت":"نوشتن یادداشت",
            "ثبت نکته شخصی برای همین پروتکل",Color.rgb(46,125,190),()->{
                if(moreDialog!=null)moreDialog.dismiss(); editNote();
            });

        TextView close=menuText("بستن",13,Color.rgb(37,87,135),true);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0,dp(10),0,dp(7));
        panel.addView(close,new LinearLayout.LayoutParams(-1,-2));
        close.setOnClickListener(v->{if(moreDialog!=null)moreDialog.dismiss();});

        moreDialog=new AlertDialog.Builder(this).setView(panel).create();
        moreDialog.show();
        if(moreDialog.getWindow()!=null) {
            moreDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            moreDialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(28),dp(430)),-2);
        }
    }

    private void saveMarker(String color) {
        getSharedPreferences("protocol_data",MODE_PRIVATE).edit()
            .putString("mark_"+protocolIndex,color).apply();
        String state=color.isEmpty()?"نشانه‌گذاری حذف شد.":"نشانه‌گذاری رنگی ذخیره شد.";
        label.setText("صفحه "+pageNo+" از ۱۱۹  •  "+state);
    }

    private void editNote() {
        android.content.SharedPreferences prefs=getSharedPreferences("protocol_data",MODE_PRIVATE);
        int navy=Color.rgb(15,61,103), blue=Color.rgb(20,119,184);
        int ink=Color.rgb(25,55,83), muted=Color.rgb(105,128,151);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16),dp(15),dp(16),dp(13));
        panel.setBackground(rounded(Color.rgb(240,247,254),Color.rgb(207,225,242)));

        LinearLayout header=new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16),dp(14),dp(16),dp(14));
        header.setBackground(rounded(navy,navy));
        TextView title=menuText("یادداشت پروتکل",18,Color.WHITE,true);
        TextView subtitle=menuText("نکته‌ها و توضیحات شخصی خود را اینجا ثبت کنید",11,Color.rgb(218,237,251),false);
        header.addView(title);
        LinearLayout.LayoutParams subParams=new LinearLayout.LayoutParams(-1,-2);
        subParams.topMargin=dp(4);
        header.addView(subtitle,subParams);
        LinearLayout.LayoutParams headParams=new LinearLayout.LayoutParams(-1,-2);
        headParams.bottomMargin=dp(13);
        panel.addView(header,headParams);

        EditText input=new EditText(this);
        input.setGravity(Gravity.TOP|Gravity.RIGHT);
        input.setTextDirection(View.TEXT_DIRECTION_RTL);
        input.setTextSize(14);
        input.setTextColor(ink);
        input.setHintTextColor(muted);
        input.setMinLines(5);
        input.setMaxLines(9);
        input.setPadding(dp(14),dp(13),dp(14),dp(13));
        input.setHint("یادداشت مربوط به این پروتکل…");
        input.setText(prefs.getString("note_"+protocolIndex,""));
        input.setBackground(rounded(Color.WHITE,Color.rgb(205,222,239)));
        input.setElevation(dp(2));
        LinearLayout.LayoutParams inputParams=new LinearLayout.LayoutParams(-1,-2);
        inputParams.bottomMargin=dp(14);
        panel.addView(input,inputParams);

        LinearLayout actions=new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel=button("بستن");
        Button delete=button("حذف");
        Button save=button("ذخیره یادداشت");
        cancel.setTextColor(muted);
        delete.setTextColor(Color.rgb(190,65,70));
        save.setTextColor(Color.WHITE);
        save.setBackground(rounded(blue,blue));
        LinearLayout.LayoutParams actionParams=new LinearLayout.LayoutParams(0,dp(46),1);
        actionParams.setMargins(dp(3),0,dp(3),0);
        actions.addView(cancel,actionParams);
        actions.addView(delete,actionParams);
        actions.addView(save,new LinearLayout.LayoutParams(0,dp(46),1.25f));
        panel.addView(actions);

        AlertDialog dialog=new AlertDialog.Builder(this).setView(panel).create();
        cancel.setOnClickListener(v->dialog.dismiss());
        delete.setOnClickListener(v->{
            prefs.edit().remove("note_"+protocolIndex).apply();
            label.setText("یادداشت این پروتکل حذف شد.");
            dialog.dismiss();
        });
        save.setOnClickListener(v->{
            prefs.edit().putString("note_"+protocolIndex,input.getText().toString().trim()).apply();
            label.setText("یادداشت پروتکل ذخیره شد.");
            dialog.dismiss();
        });
        dialog.show();
        if(dialog.getWindow()!=null){
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(28),dp(430)),-2);
        }
    }
    @Override public void onBackPressed() { finish(); }

    @Override protected void onDestroy() {
        try {
            if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();
            if(renderer!=null)renderer.close();
            if(pfd!=null)pfd.close();
            if(replacementPage!=null)replacementPage.destroy();
        } catch(Exception ignored) {}
        super.onDestroy();
    }
}