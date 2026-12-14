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

    private void showMoreMenu() {
        if(protocolIndex<0) return;
        android.content.SharedPreferences prefs=getSharedPreferences("protocol_data",MODE_PRIVATE);
        String[] options={"نشانه‌گذاری زرد","نشانه‌گذاری قرمز","نشانه‌گذاری سبز","حذف نشانه‌گذاری",
            prefs.getBoolean("favorite_"+protocolIndex,false)?"حذف از علاقه‌مندی‌ها":"افزودن به علاقه‌مندی‌ها",
            prefs.getString("note_"+protocolIndex,"").isEmpty()?"نوشتن یادداشت":"مشاهده / ویرایش یادداشت"};
        new AlertDialog.Builder(this).setTitle("بیشتر").setItems(options,(dialog,which)->{
            if(which==0)saveMarker("yellow");
            else if(which==1)saveMarker("red");
            else if(which==2)saveMarker("green");
            else if(which==3)saveMarker("");
            else if(which==4) {
                boolean next=!prefs.getBoolean("favorite_"+protocolIndex,false);
                prefs.edit().putBoolean("favorite_"+protocolIndex,next).apply();
                new AlertDialog.Builder(this).setMessage(next?"به علاقه‌مندی‌ها افزوده شد.":"از علاقه‌مندی‌ها حذف شد.")
                    .setPositiveButton("باشه",null).show();
            } else if(which==5)editNote();
        }).show();
    }

    private void saveMarker(String color) {
        getSharedPreferences("protocol_data",MODE_PRIVATE).edit()
            .putString("mark_"+protocolIndex,color).apply();
        String state=color.isEmpty()?"نشانه‌گذاری حذف شد.":"نشانه‌گذاری رنگی ذخیره شد.";
        label.setText("صفحه "+pageNo+" از ۱۱۹  •  "+state);
    }

    private void editNote() {
        android.content.SharedPreferences prefs=getSharedPreferences("protocol_data",MODE_PRIVATE);
        EditText input=new EditText(this);
        input.setGravity(Gravity.TOP|Gravity.RIGHT);
        input.setMinLines(4);
        input.setHint("یادداشت مربوط به این پروتکل…");
        input.setText(prefs.getString("note_"+protocolIndex,""));
        new AlertDialog.Builder(this).setTitle("یادداشت پروتکل").setView(input)
            .setNegativeButton("بستن",(d,w)->d.dismiss())
            .setNeutralButton("حذف یادداشت",(d,w)->{
                prefs.edit().remove("note_"+protocolIndex).apply();
            })
            .setPositiveButton("ذخیره",(d,w)->{
                prefs.edit().putString("note_"+protocolIndex,input.getText().toString().trim()).apply();
            }).show();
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