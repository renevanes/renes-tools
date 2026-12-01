package nl.rene.tools;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/**
 * Een PDF (A4) van wat de Documentlezer toont: koppen, alinea's met opmaak, lijsten, tabellen als regels met " | ",
 * vaste tekst in een vast lettertype en plaatjes op de breedte van de pagina. Lange alinea's lopen door op de volgende pagina.
 */
final class DocPdf {
    private DocPdf() { }

    static final int B = 595, H = 842, MARGE = 48;

    static final class Pen {
        final PdfDocument doc = new PdfDocument(); PdfDocument.Page pagina; Canvas c; float y; int nr;
        void nieuw() { if (pagina != null) doc.finishPage(pagina); pagina = doc.startPage(new PdfDocument.PageInfo.Builder(B, H, ++nr).create()); c = pagina.getCanvas(); y = MARGE; }
        float over() { return H - MARGE - y; }
    }

    static void maak(DocModel m, File uit) throws Exception {
        Pen p = new Pen();
        p.nieuw();
        int breed = B - 2 * MARGE;
        if (!m.titel.isEmpty()) tekst(p, opmaak(DocModel.tekst(m.titel)), 18, true, false, breed, 0, 14);
        int[] tel = new int[10];
        for (DocModel.Blok b : m.blokken) {
            if (!"li".equals(b.soort)) java.util.Arrays.fill(tel, 0);
            switch (b.soort) {
                case "kop": tekst(p, opmaak(b.runs), b.n <= 1 ? 17 : b.n == 2 ? 15 : 13, true, false, breed, 0, 8); break;
                case "p": tekst(p, opmaak(b.runs), 11, false, false, breed, 0, 7); break;
                case "li": {
                    int n = Math.max(0, Math.min(8, b.n));
                    tel[n]++; java.util.Arrays.fill(tel, n + 1, tel.length, 0);
                    SpannableStringBuilder s = new SpannableStringBuilder(b.o ? tel[n] + ". " : "• ");
                    s.append(opmaak(b.runs));
                    tekst(p, s, 11, false, false, breed - 16 * (b.n + 1), 16 * (b.n + 1), 4);
                    break;
                }
                case "pre": tekst(p, new SpannableStringBuilder(b.x), 9, false, true, breed, 0, 7); break;
                case "sectie": tekst(p, new SpannableStringBuilder(b.x), 14, true, false, breed, 0, 8); break;
                case "meta": tekst(p, new SpannableStringBuilder(b.k + ": " + b.v), 10, false, false, breed, 0, 2); break;
                case "bestand": tekst(p, new SpannableStringBuilder("📎 " + b.naam), 10, false, false, breed, 0, 2); break;
                case "hr": if (p.over() < 20) p.nieuw(); p.c.drawLine(MARGE, p.y + 6, B - MARGE, p.y + 6, lijn()); p.y += 14; break;
                case "tabel":
                    for (List<List<DocModel.Run>> rij : b.rijen) {
                        StringBuilder r = new StringBuilder();
                        for (int i = 0; i < rij.size(); i++) { if (i > 0) r.append("  |  "); r.append(DocModel.plat(rij.get(i)).replace('\n', ' ')); }
                        tekst(p, new SpannableStringBuilder(r), 9, false, false, breed, 0, 1);
                    }
                    p.y += 6;
                    break;
                case "beeld": beeld(p, b.beeld, breed); break;
                default: break;
            }
        }
        p.doc.finishPage(p.pagina);
        try (FileOutputStream o = new FileOutputStream(uit)) { p.doc.writeTo(o); }
        finally { p.doc.close(); }
    }

    private static Paint lijn() { Paint l = new Paint(); l.setColor(Color.GRAY); l.setStrokeWidth(0.7f); return l; }

    static SpannableStringBuilder opmaak(List<DocModel.Run> runs) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        for (DocModel.Run r : runs) {
            int van = s.length();
            s.append(r.x);
            int tot = s.length();
            if (r.b && r.i) s.setSpan(new StyleSpan(Typeface.BOLD_ITALIC), van, tot, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (r.b) s.setSpan(new StyleSpan(Typeface.BOLD), van, tot, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (r.i) s.setSpan(new StyleSpan(Typeface.ITALIC), van, tot, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (r.u || !r.a.isEmpty()) s.setSpan(new UnderlineSpan(), van, tot, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (r.s) s.setSpan(new StrikethroughSpan(), van, tot, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    /** Tekst zetten; past hij niet meer op de pagina, dan regel voor regel door op de volgende. */
    private static void tekst(Pen p, CharSequence s, float grootte, boolean vet, boolean vast, int breed, int inspring, float erna) {
        if (s.length() == 0) return;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.BLACK);
        tp.setTextSize(grootte);
        tp.setTypeface(vast ? Typeface.MONOSPACE : vet ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), tp, Math.max(50, breed)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0, 1.15f).build();
        int regel = 0;
        while (regel < l.getLineCount()) {
            if (p.over() < l.getLineBottom(regel) - l.getLineTop(regel)) p.nieuw();
            int eerste = regel; float ruimte = p.over();
            while (regel < l.getLineCount() && l.getLineBottom(regel) - l.getLineTop(eerste) <= ruimte) regel++;
            if (regel == eerste) regel++; // een regel die nergens past: toch zetten
            float top = l.getLineTop(eerste), hoogte = l.getLineBottom(regel - 1) - top;
            p.c.save();
            p.c.translate(MARGE + inspring, p.y - top);
            p.c.clipRect(0, top, breed, top + hoogte);
            l.draw(p.c);
            p.c.restore();
            p.y += hoogte;
            if (regel < l.getLineCount()) p.nieuw();
        }
        p.y += erna;
    }

    private static void beeld(Pen p, byte[] data, int breed) {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return;
        int s = 1; while (Math.max(o.outWidth, o.outHeight) / s > 2000) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options(); o2.inSampleSize = s;
        Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        if (bm == null) return;
        try {
            float w = Math.min(breed, bm.getWidth()), h = w * bm.getHeight() / bm.getWidth();
            float maxH = H - 2 * MARGE;
            if (h > maxH) { w = w * maxH / h; h = maxH; }
            if (p.over() < h) p.nieuw();
            p.c.drawBitmap(bm, null, new android.graphics.RectF(MARGE, p.y, MARGE + w, p.y + h), new Paint(Paint.FILTER_BITMAP_FLAG));
            p.y += h + 8;
        } finally { bm.recycle(); }
    }
}
