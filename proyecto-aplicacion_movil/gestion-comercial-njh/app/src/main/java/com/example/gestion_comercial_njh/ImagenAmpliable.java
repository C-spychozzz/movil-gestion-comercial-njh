package com.example.gestion_comercial_njh;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import androidx.appcompat.widget.AppCompatImageView;

final class ImagenAmpliable extends AppCompatImageView {
    private final Bitmap imagen;
    private final Matrix matriz = new Matrix();
    private final ScaleGestureDetector pellizco;
    private final GestureDetector gesto;
    private float base, escala, x, y;

    ImagenAmpliable(Context context, Bitmap imagen) {
        super(context);
        this.imagen = imagen;
        setScaleType(ScaleType.MATRIX);
        setImageBitmap(imagen);
        pellizco = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                ampliar(escala * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        pellizco.setQuickScaleEnabled(false);
        gesto = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent evento) { return true; }

            @Override public boolean onDoubleTap(MotionEvent evento) {
                ampliar(escala > base * 1.01f ? base : base * 2.5f, evento.getX(), evento.getY());
                return true;
            }

            @Override public boolean onScroll(MotionEvent inicio, MotionEvent actual, float dx, float dy) {
                if (!pellizco.isInProgress() && actual.getPointerCount() == 1 && escala > base) {
                    x -= dx;
                    y -= dy;
                    dibujar();
                }
                return true;
            }
        });
    }

    @Override protected void onSizeChanged(int ancho, int alto, int anteriorAncho, int anteriorAlto) {
        super.onSizeChanged(ancho, alto, anteriorAncho, anteriorAlto);
        base = Math.min((float) ancho / imagen.getWidth(), (float) alto / imagen.getHeight());
        escala = base;
        x = y = 0;
        dibujar();
    }

    private void ampliar(float destino, float focoX, float focoY) {
        if (base <= 0) return;
        float nueva = Math.max(base, Math.min(destino, base * 5));
        float factor = nueva / escala;
        x = focoX - (focoX - x) * factor;
        y = focoY - (focoY - y) * factor;
        escala = nueva;
        dibujar();
    }

    private void dibujar() {
        x = ajustar(x, getWidth(), escala * imagen.getWidth());
        y = ajustar(y, getHeight(), escala * imagen.getHeight());
        matriz.setScale(escala, escala);
        matriz.postTranslate(x, y);
        setImageMatrix(matriz);
    }

    private static float ajustar(float posicion, float ventana, float contenido) {
        if (contenido <= ventana) return (ventana - contenido) / 2;
        return Math.max(ventana - contenido, Math.min(0, posicion));
    }

    @Override public boolean onTouchEvent(MotionEvent evento) {
        pellizco.onTouchEvent(evento);
        gesto.onTouchEvent(evento);
        return true;
    }
}
