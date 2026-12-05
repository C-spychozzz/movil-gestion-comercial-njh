package com.example.gestion_comercial_njh;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import com.example.gestion_comercial_njh.data.Contrato.Dashboard;
import com.example.gestion_comercial_njh.data.Contrato.Existencias;
import com.example.gestion_comercial_njh.databinding.ScreenDashboardBinding;
import com.github.mikephil.charting.charts.BarLineChartBase;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.google.android.material.color.MaterialColors;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static com.example.gestion_comercial_njh.MainActivity.visible;

final class GraficosDashboard {
    private final ScreenDashboardBinding b;
    private final Context contexto;
    private final DateTimeFormatter fecha;
    private final NumberFormat soles;
    private final int texto, primario, secundario, terciario;
    private Dashboard anterior;
    private boolean conStock;

    GraficosDashboard(ScreenDashboardBinding binding) {
        b = binding;
        contexto = b.getRoot().getContext();
        var idioma = contexto.getResources().getConfiguration().getLocales().get(0);
        fecha = DateTimeFormatter.ofPattern("dd/MM", idioma);
        soles = NumberFormat.getNumberInstance(idioma);
        soles.setMinimumFractionDigits(2);
        soles.setMaximumFractionDigits(2);
        texto = color(com.google.android.material.R.attr.colorOnSurface);
        primario = color(androidx.appcompat.R.attr.colorPrimary);
        secundario = color(com.google.android.material.R.attr.colorTertiary);
        terciario = color(androidx.appcompat.R.attr.colorError);
        for (BarLineChartBase<?> grafico : List.of(b.stockChart, b.activityChart, b.salesChart)) configurar(grafico);
        detalle(b.activityDetails, b.activityValues);
        detalle(b.salesDetails, b.salesValues);
    }

    void mostrar(Dashboard datos, boolean permiteStock) {
        if (datos == anterior && permiteStock == conStock) return;
        anterior = datos;
        conStock = permiteStock;
        stock(datos == null || !permiteStock ? null : datos.existencias);
        actividad(datos);
        ventas(datos);
    }

    private void configurar(BarLineChartBase<?> grafico) {
        grafico.getDescription().setEnabled(false);
        grafico.getLegend().setEnabled(false);
        grafico.getLegend().setTextColor(texto);
        grafico.setTouchEnabled(false);
        grafico.getAxisRight().setEnabled(false);
        grafico.getAxisLeft().setAxisMinimum(0);
        grafico.getAxisLeft().setTextColor(texto);
        grafico.getAxisLeft().setGridColor(color(com.google.android.material.R.attr.colorOutlineVariant));
        grafico.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
        grafico.getXAxis().setTextColor(texto);
        grafico.getXAxis().setGranularity(1);
        grafico.getXAxis().setDrawGridLinesEnabled(false);
        grafico.getXAxis().setAvoidFirstLastClippingEnabled(true);
    }

    private void stock(Existencias stock) {
        boolean mostrar = stock != null && stock.productosActivos > 0;
        visible(b.stockChart, mostrar);
        if (!mostrar) return;
        var etiquetas = List.of(contexto.getString(R.string.dashboard_stock_enough),
                contexto.getString(R.string.dashboard_stock_low), contexto.getString(R.string.dashboard_stock_empty));
        var barras = barras(List.of(new BarEntry<>(0, stock.productosActivos - stock.stockBajo - stock.agotados, null, null),
                new BarEntry<>(1, stock.stockBajo, null, null), new BarEntry<>(2, stock.agotados, null, null)), "", primario);
        barras.setColors(primario, secundario, terciario);
        b.stockChart.getAxisLeft().setGranularity(1);
        b.stockChart.getAxisLeft().setAxisMaximum(stock.productosActivos);
        b.stockChart.getXAxis().setValueFormatter(new IndexAxisValueFormatter(etiquetas));
        b.stockChart.getXAxis().setLabelCount(etiquetas.size());
        b.stockChart.setData(new BarData(barras));
        b.stockChart.invalidate();
    }

    private void actividad(Dashboard datos) {
        var dias = datos == null || !datos.consultaMovimientos || datos.actividad == null
                ? List.<com.example.gestion_comercial_njh.data.Contrato.ActividadDiaria>of() : datos.actividad;
        boolean mostrar = dias.stream().anyMatch(dia -> dia.entradas > 0 || dia.ventas > 0);
        visible(b.activityChart, mostrar);
        visible(b.activityDetails, mostrar);
        if (!mostrar) { visible(b.activityValues, false); return; }
        var etiquetas = new ArrayList<String>();
        var entradas = new ArrayList<BarEntry<Void>>();
        var salidas = new ArrayList<BarEntry<Void>>();
        var valores = new ArrayList<String>();
        for (var dia : dias) {
            int i = etiquetas.size();
            String etiqueta = etiqueta(dia.dia);
            etiquetas.add(etiqueta);
            entradas.add(new BarEntry<>(i, dia.entradas, null, null));
            salidas.add(new BarEntry<>(i, dia.ventas, null, null));
            valores.add(contexto.getString(R.string.dashboard_activity_day, etiqueta, dia.entradas, dia.ventas));
        }
        var datosBarras = new BarData(barras(entradas, contexto.getString(R.string.dashboard_chart_entries), primario),
                barras(salidas, contexto.getString(R.string.dashboard_chart_sales), secundario));
        datosBarras.setBarWidth(0.32f);
        b.activityChart.getLegend().setEnabled(true);
        b.activityChart.getAxisLeft().setGranularity(1);
        fechas(b.activityChart, etiquetas);
        b.activityChart.getXAxis().setCenterAxisLabelsEnabled(true);
        b.activityChart.getXAxis().setAxisMinimum(0);
        b.activityChart.getXAxis().setAxisMaximum(etiquetas.size());
        b.activityChart.setData(datosBarras);
        b.activityChart.groupBars(0, 0.28f, 0.04f);
        b.activityValues.setText(String.join("\n", valores));
        b.activityChart.invalidate();
    }

    private void ventas(Dashboard datos) {
        var dias = datos == null || !datos.consultaValorVentas || datos.ventasDiarias == null
                ? List.<com.example.gestion_comercial_njh.data.Contrato.VentaDiaria>of() : datos.ventasDiarias;
        boolean mostrar = dias.stream().anyMatch(dia -> dia.cantidad > 0);
        visible(b.salesChart, mostrar);
        visible(b.salesDetails, mostrar);
        if (!mostrar) {
            visible(b.salesValues, false);
            return;
        }
        var etiquetas = new ArrayList<String>();
        var importes = new ArrayList<Entry<Void>>();
        var valores = new ArrayList<String>();
        for (var dia : dias) {
            importes.add(new Entry<>(etiquetas.size(), dia.total.floatValue(), null, null));
            String etiqueta = etiqueta(dia.dia);
            etiquetas.add(etiqueta);
            valores.add(contexto.getString(R.string.dashboard_sales_day, etiqueta, soles.format(dia.total)));
        }
        var linea = new LineDataSet<Void>(importes, "");
        linea.setColor(primario);
        linea.setCircleColor(primario);
        linea.setLineWidth(2);
        linea.setDrawValuesEnabled(false);
        fechas(b.salesChart, etiquetas);
        b.salesChart.setData(new LineData(linea));
        b.salesValues.setText(String.join("\n", valores));
        b.salesChart.invalidate();
    }

    private static void fechas(BarLineChartBase<?> grafico, List<String> etiquetas) {
        grafico.getXAxis().setValueFormatter(new IndexAxisValueFormatter(etiquetas));
        grafico.getXAxis().setLabelCount(etiquetas.size());
    }

    private static BarDataSet<Void> barras(List<BarEntry<Void>> entradas, String etiqueta, int color) {
        var barras = new BarDataSet<Void>(entradas, etiqueta);
        barras.setColor(color);
        barras.setDrawValuesEnabled(false);
        return barras;
    }

    private void detalle(TextView boton, TextView valores) {
        boton.setOnClickListener(v -> {
            boolean abrir = valores.getVisibility() != View.VISIBLE;
            visible(valores, abrir);
            boton.setText(abrir ? R.string.dashboard_hide_values : R.string.dashboard_show_values);
        });
    }

    private String etiqueta(String dia) { return LocalDate.parse(dia.substring(0, 10)).format(fecha); }
    private int color(int atributo) { return MaterialColors.getColor(b.getRoot(), atributo); }
}
