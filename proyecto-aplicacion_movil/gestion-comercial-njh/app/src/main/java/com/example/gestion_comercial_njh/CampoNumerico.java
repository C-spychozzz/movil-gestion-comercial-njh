package com.example.gestion_comercial_njh;

import android.widget.EditText;
import com.google.android.material.textfield.TextInputLayout;
import java.math.BigDecimal;

final class CampoNumerico {
    private CampoNumerico() {}

    static void flechas(EditText entrada, int etiqueta, BigDecimal minimo, BigDecimal maximo, BigDecimal paso) {
        TextInputLayout campo = null;
        for (var padre = entrada.getParent(); padre != null; padre = padre.getParent()) {
            if (padre instanceof TextInputLayout) {
                campo = (TextInputLayout) padre;
                break;
            }
        }
        if (campo == null) throw new IllegalArgumentException("Se requiere TextInputLayout");
        var recursos = entrada.getResources();
        campo.setStartIconDrawable(R.drawable.njh_number_down);
        campo.setStartIconContentDescription(recursos.getString(R.string.number_decrease, recursos.getString(etiqueta)));
        campo.setStartIconOnClickListener(v -> ajustar(entrada, minimo, maximo, paso.negate()));
        campo.setEndIconMode(TextInputLayout.END_ICON_CUSTOM);
        campo.setEndIconDrawable(R.drawable.njh_number_up);
        campo.setEndIconContentDescription(recursos.getString(R.string.number_increase, recursos.getString(etiqueta)));
        campo.setEndIconOnClickListener(v -> ajustar(entrada, minimo, maximo, paso));
    }

    static void unidades(EditText entrada, int etiqueta, int minimo) {
        flechas(entrada, etiqueta, BigDecimal.valueOf(minimo), BigDecimal.valueOf(Integer.MAX_VALUE), BigDecimal.ONE);
    }

    private static void ajustar(EditText entrada, BigDecimal minimo, BigDecimal maximo, BigDecimal cambio) {
        if (!entrada.isEnabled()) return;
        BigDecimal actual;
        try { actual = new BigDecimal(entrada.getText().toString().trim().replace(',', '.')); }
        catch (NumberFormatException e) { actual = minimo.signum() == 0 ? minimo : minimo.subtract(BigDecimal.ONE); }
        BigDecimal ajustado = actual.add(cambio).max(minimo).min(maximo);
        entrada.setText(ajustado.stripTrailingZeros().toPlainString());
        entrada.setSelection(entrada.length());
    }
}
