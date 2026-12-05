package com.example.gestion_comercial_njh;

import android.app.DatePickerDialog;
import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.LocationManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.location.LocationManagerCompat;
import androidx.core.os.CancellationSignal;

import com.example.gestion_comercial_njh.databinding.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.Point;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static com.example.gestion_comercial_njh.InventarioViewModel.Pantalla;
import static com.example.gestion_comercial_njh.MainActivity.*;
import static com.example.gestion_comercial_njh.VistasAcceso.*;
import static com.example.gestion_comercial_njh.VistasInventario.etiqueta;
import static com.example.gestion_comercial_njh.VistasInventario.fecha;
import static com.example.gestion_comercial_njh.data.Contrato.*;
import static org.maplibre.android.style.layers.PropertyFactory.*;

final class VistasConsultas {
    private final MainActivity vista;
    private final InventarioViewModel vm;
    private final LayoutInflater inflater;
    private Runnable permisoUbicacion;
    private final androidx.activity.result.ActivityResultLauncher<String[]> solicitarUbicacion;

    VistasConsultas(MainActivity vista) {
        this.vista = vista;
        vm = vista.vm;
        inflater = vista.getLayoutInflater();
        solicitarUbicacion = vista.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), permisos -> {
                    Runnable respuesta = permisoUbicacion;
                    permisoUbicacion = null;
                    if (respuesta != null) respuesta.run();
                });
    }

    void dashboard() {
        var b = ScreenDashboardBinding.inflate(inflater);
        var graficos = new GraficosDashboard(b);
        b.inventory.setOnClickListener(v -> vm.destino("INVENTARIO"));
        b.sales.setOnClickListener(v -> vm.destino("VENTAS"));
        b.retry.setOnClickListener(v -> vm.dashboard());
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            boolean disponible = e.enLinea && e.permite("DASHBOARD.CONSULTAR");
            Dashboard datos = disponible ? e.dashboard : null;
            visible(b.inventory, e.permite(CATALOGO));
            visible(b.stockSection, datos != null && e.permite(STOCK));
            if (datos != null) {
                Existencias stock = datos.existencias;
                b.units.setText(stock == null ? "" : vista.getString(R.string.stock_units, stock.unidades));
                visible(b.units, stock != null);
                b.summary.setText(stock == null ? vista.getText(R.string.no_stock_summary) :
                        vista.getString(R.string.dashboard_stock_chart_summary, stock.productosActivos, stock.agotados,
                                stock.stockBajo, stock.productosActivos - stock.agotados - stock.stockBajo));
            }
            visible(b.movementSection, datos != null && datos.consultaMovimientos);
            visible(b.activitySection, datos != null && datos.consultaMovimientos && datos.actividad != null);
            visible(b.salesSection, datos != null && datos.consultaValorVentas && datos.actividad != null);
            visible(b.sales, e.permite(Concepto.SALIDA_VENTA.permiso));
            b.activityScope.setText(e.permite(TODOS) ? R.string.dashboard_scope_all : R.string.dashboard_scope_own);
            if (datos != null) b.activityPeriod.setText("America/Lima".equals(datos.zonaHoraria)
                    ? R.string.dashboard_period : R.string.dashboard_period_utc);
            graficos.mostrar(datos, e.permite(STOCK));
            if (datos != null && datos.consultaMovimientos && datos.actividad != null) {
                long entradas = 0, ventas = 0;
                var valor = java.math.BigDecimal.ZERO;
                for (ActividadDiaria dia : datos.actividad) {
                    entradas += dia.entradas;
                    ventas += dia.ventas;
                    if (dia.valorEstimado != null) valor = valor.add(dia.valorEstimado);
                }
                b.activityTotal.setText(entradas == 0 && ventas == 0 ? vista.getText(R.string.no_confirmed) :
                        vista.getString(R.string.dashboard_activity_total, entradas, ventas));
                var formatoImporte = java.text.NumberFormat.getNumberInstance(vista.getResources()
                        .getConfiguration().getLocales().get(0));
                formatoImporte.setMinimumFractionDigits(2);
                b.salesValue.setText(datos.totalVentasRegistradas == null ? "" :
                        datos.ventasDiarias != null && datos.ventasDiarias.stream().noneMatch(dia -> dia.cantidad > 0)
                                ? vista.getText(R.string.dashboard_no_sales) :
                        vista.getString(R.string.dashboard_total_soles, formatoImporte.format(datos.totalVentasRegistradas)));
                visible(b.legacyEstimate, valor.signum() != 0);
                b.legacyEstimate.setText(vista.getString(R.string.dashboard_legacy_soles, formatoImporte.format(valor)));
            }
            b.movements.removeViews(1, b.movements.getChildCount() - 1);
            if (datos != null && datos.consultaMovimientos)
                for (Confirmado movimiento : datos.movimientos)
                    fila(b.movements, movimiento.producto, descripcionMovimiento(movimiento), null);
            visible(b.empty, b.movements.getChildCount() == 1);
            aviso(b.status, estado(disponible, R.string.loading_dashboard));
            visible(b.retry, disponible && !e.ocupado && (e.error != null || datos == null));
        }, () -> {});
    }

    void reportes() {
        var b = ScreenReportsBinding.inflate(inflater);
        var e = vm.estado();
        var ids = new ArrayList<Long>();
        var productosVisibles = new ArrayList<String>();
        var filasVisibles = new ArrayList<List<String>>();
        Long[] producto = {e.productoReporte};
        String[] fechas = {e.desdeReporte, e.hastaReporte};
        b.mode.check(e.modoStock ? R.id.report_stock : R.id.report_movements);
        Runnable actualizarPdf = () -> {
            boolean stock = b.mode.getCheckedRadioButtonId() == R.id.report_stock;
            b.exportPdf.setEnabled(vm.puedeExportarReporte(stock, producto[0],
                    stock ? null : fechas[0], stock ? null : fechas[1]));
        };
        Runnable aplicarFiltros = () -> {
            boolean stock = b.mode.getCheckedRadioButtonId() == R.id.report_stock;
            boolean invertido = !stock && fechas[0] != null && fechas[1] != null && fechas[0].compareTo(fechas[1]) > 0;
            aviso(b.filterError, invertido ? R.string.date_range_error : 0);
            if (!invertido) vm.filtrosReporte(stock, producto[0], stock ? null : fechas[0], stock ? null : fechas[1]);
            actualizarPdf.run();
        };
        b.product.setOnItemClickListener((p, v, i, id) -> {
            producto[0] = ids.get(i);
            aplicarFiltros.run();
        });
        b.from.setOnClickListener(v -> elegirFecha(fechas[0], ISO -> {
            fechas[0] = ISO;
            ponerFechas(b, fechas);
            aplicarFiltros.run();
        }));
        b.to.setOnClickListener(v -> elegirFecha(fechas[1], ISO -> {
            fechas[1] = ISO;
            ponerFechas(b, fechas);
            aplicarFiltros.run();
        }));
        ponerFechas(b, fechas);
        b.mode.setOnCheckedChangeListener((g, id) -> {
            visible(b.period, id == R.id.report_movements);
            aplicarFiltros.run();
        });
        b.exportPdf.setOnClickListener(v -> {
            boolean stock = b.mode.getCheckedRadioButtonId() == R.id.report_stock;
            if (!stock && fechas[0] != null && fechas[1] != null && fechas[0].compareTo(fechas[1]) > 0) {
                aviso(b.filterError, R.string.date_range_error);
                return;
            }
            vm.reportePdf(stock, producto[0], stock ? null : fechas[0], stock ? null : fechas[1], vista::abrirPdf, () -> {
                if (vista.isFinishing() || vista.isDestroyed()) return;
                new MaterialAlertDialogBuilder(vista).setTitle(R.string.report_no_pdf)
                        .setMessage(R.string.report_no_pdf_help).setPositiveButton(android.R.string.ok, null).show();
            });
        });
        b.clear.setOnClickListener(v -> {
            producto[0] = null;
            fechas[0] = fechas[1] = null;
            ponerFechas(b, fechas);
            b.product.setText(vista.getText(R.string.all_products), false);
            aplicarFiltros.run();
        });
        b.more.setOnClickListener(v -> vm.actualizarReporte(true));
        vista.mostrar(b.getRoot(), () -> {
            boolean stock = e.permite("REPORTES.CONSULTAR_STOCK") && e.permite(STOCK);
            boolean kardex = e.permite("REPORTES.CONSULTAR_MOVIMIENTOS");
            boolean disponible = e.enLinea && (stock || kardex);
            visible(b.reportStock, stock);
            visible(b.reportMovements, kardex);
            if (stock && !kardex) b.mode.check(R.id.report_stock);
            if (!stock && kardex) b.mode.check(R.id.report_movements);
            visible(b.period, kardex && b.mode.getCheckedRadioButtonId() == R.id.report_movements);
            ids.clear();
            ids.add(null);
            var nombres = new ArrayList<String>();
            nombres.add(vista.getString(R.string.all_products));
            if (e.permite(CATALOGO) && e.copia != null) for (Producto p : e.copia.productos) {
                ids.add(p.idProducto);
                nombres.add(vista.getString(R.string.sku_category, p.sku, p.nombre));
            }
            if (!nombres.equals(productosVisibles)) {
                b.product.setAdapter(new ArrayAdapter<>(vista, android.R.layout.simple_dropdown_item_1line, nombres));
                productosVisibles.clear();
                productosVisibles.addAll(nombres);
            }
            if (!ids.contains(producto[0])) producto[0] = null;
            String seleccionado = nombres.get(Math.max(0, ids.indexOf(producto[0])));
            if (!seleccionado.contentEquals(b.product.getText())) b.product.setText(seleccionado, false);
            visible(b.productBox, ids.size() > 1);
            actualizarPdf.run();
            b.clear.setEnabled(disponible && !e.ocupado);
            visible(b.progress, disponible && e.ocupado);
            var filas = new ArrayList<List<String>>();
            if (disponible && e.modoStock && stock && e.reporteStock != null) for (FilaStock fila : e.reporteStock) {
                int cantidad = fila.stockConfirmado;
                String saldo = cantidad == 0 ? vista.getString(R.string.stock_zero) :
                        vista.getString(cantidad <= fila.stockMinimo ? R.string.stock_low : R.string.stock_units, cantidad);
                filas.add(java.util.Arrays.asList(fila.nombre,
                        vista.getString(R.string.sku_category, fila.sku, fila.categoria) + "\n" + saldo));
            }
            if (disponible && !e.modoStock && kardex && e.reporteMovimientos != null)
                for (Confirmado fila : e.reporteMovimientos)
                    filas.add(java.util.Arrays.asList(fila.producto, descripcionMovimiento(fila)));
            if (!filas.equals(filasVisibles)) {
                filasVisibles.clear();
                filasVisibles.addAll(filas);
                b.rows.removeAllViews();
                for (var fila : filas) fila(b.rows, fila.get(0), fila.get(1), null);
            }
            int mensaje = estado(disponible, R.string.loading_report);
            boolean sinDatos = e.modoStock ? e.reporteStock == null : e.reporteMovimientos == null;
            if (mensaje == 0 && e.errorReporte) mensaje = R.string.request_failed;
            if (mensaje == 0 && sinDatos) mensaje = R.string.loading_report;
            if (mensaje == 0 && filas.isEmpty()) {
                boolean filtros = e.productoReporte != null || e.desdeReporte != null || e.hastaReporte != null;
                mensaje = filtros ? R.string.empty_results : e.modoStock ? R.string.no_stock_summary : R.string.no_confirmed;
            }
            aviso(b.status, mensaje);
            visible(b.more, disponible && e.cursorReporte != null && !filas.isEmpty());
            b.more.setEnabled(!e.ocupado);
        }, () -> {});
        aplicarFiltros.run();
    }

    void auditoria() {
        var b = ScreenAuditBinding.inflate(inflater);
        var adaptador = new FilasConsulta();
        b.rows.setAdapter(adaptador);
        b.retry.setOnClickListener(v -> vm.eventos(false));
        b.more.setOnClickListener(v -> vm.eventos(true));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            boolean disponible = e.enLinea && e.permite("AUDITORIA.CONSULTAR");
            var filas = new ArrayList<FilasConsulta.Fila>();
            if (disponible && e.eventos != null) for (Evento evento : e.eventos)
                filas.add(new FilasConsulta.Fila("evento:" + evento.idEvento, auditoria(evento.accion),
                        fecha(evento.fechaHoraUtc) + "\n" + referencia(evento), false, () -> vm.evento(evento.idEvento)));
            visible(b.rows, disponible);
            adaptador.submitList(filas);
            visible(b.progress, disponible && e.ocupado);
            int mensaje = estado(disponible, R.string.loading_events);
            if (mensaje == 0 && e.eventos != null && e.eventos.isEmpty()) mensaje = R.string.no_events;
            aviso(b.status, mensaje);
            visible(b.retry, disponible && !e.ocupado && (e.error != null || e.eventos == null));
            visible(b.more, disponible && e.cursorEventos != null);
            b.more.setEnabled(!e.ocupado);
        }, () -> {});
    }

    void evento() {
        var b = ScreenAuditEventBinding.inflate(inflater);
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            Evento evento = e.enLinea && e.permite("AUDITORIA.CONSULTAR") ? e.evento : null;
            b.action.setText(evento == null ? "" : auditoria(evento.accion));
            b.reference.setText(evento == null ? "" : referencia(evento));
            b.author.setText(evento == null ? "" : vista.getString(R.string.audit_author, evento.autor));
            b.time.setText(evento == null ? "" : fecha(evento.fechaHoraUtc));
            aviso(b.status, evento != null ? 0 : e.enLinea ? R.string.no_access : R.string.online_required);
        }, () -> vm.ir(Pantalla.AUDITORIA));
    }

    void mapa() {
        var b = ScreenMapBinding.inflate(inflater);
        MapView[] mapa = {null};
        int[] estadoMapa = {R.string.map_loading};
        b.directions.setOnClickListener(v -> {
            var e = vm.estado();
            Negocio negocio = e.copia != null && e.permite(NEGOCIO) ? e.copia.negocio : null;
            if (!tieneUbicacion(negocio)) return;
            String punto = negocio.latitud.toPlainString() + "," + negocio.longitud.toPlainString();
            aviso(b.directionsStatus, 0);
            try {
                vista.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("geo:" + punto + "?q=" + Uri.encode(punto + "(" + negocio.nombreComercial + ")"))));
            } catch (ActivityNotFoundException ex) {
                aviso(b.directionsStatus, R.string.no_map_app);
            }
        });
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            Negocio negocio = e.copia != null && e.permite(NEGOCIO) ? e.copia.negocio : null;
            b.business.setText(negocio == null ? "" : negocio.nombreComercial);
            b.address.setText(negocio == null ? "" : negocio.direccionFisica);
            boolean ubicacion = tieneUbicacion(negocio);
            visible(b.directions, ubicacion);
            if (!ubicacion) aviso(b.directionsStatus, 0);
            boolean mostrar = e.enLinea && ubicacion;
            visible(b.attribution, mostrar);
            if (!mostrar) {
                if (mapa[0] != null) visible(mapa[0], false);
                aviso(b.status, !e.permite(NEGOCIO) ? R.string.no_access :
                        !e.enLinea ? R.string.online_required : R.string.map_no_location);
                return;
            }
            aviso(b.status, estadoMapa[0]);
            if (mapa[0] != null) { visible(mapa[0], true); return; }
            MapLibre.getInstance(vista);
            MapView bloque = (MapView) b.mapStub.inflate();
            mapa[0] = bloque;
            enlazarMapa(bloque);
            LatLng punto = new LatLng(negocio.latitud.doubleValue(), negocio.longitud.doubleValue());
            bloque.addOnDidFailLoadingMapListener(e1 -> {
                estadoMapa[0] = R.string.map_error;
                if (vm.estado().enLinea && vm.estado().permite(NEGOCIO)) aviso(b.status, estadoMapa[0]);
            });
            bloque.getMapAsync(map -> {
                map.getUiSettings().setLogoEnabled(false);
                map.setCameraPosition(new CameraPosition.Builder().target(punto).zoom(16).build());
                String estilo = (vista.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES ? "dark" : "liberty";
                map.setStyle(new Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + estilo), style -> {
                    style.addSource(new GeoJsonSource("njh-tienda", Feature.fromGeometry(
                            Point.fromLngLat(punto.getLongitude(), punto.getLatitude()))));
                    style.addLayer(new CircleLayer("njh-marcador", "njh-tienda").withProperties(
                            circleRadius(8f), circleColor(vista.getColor(R.color.njh_primary)),
                            circleStrokeWidth(2f), circleStrokeColor(vista.getColor(R.color.njh_surface))));
                    estadoMapa[0] = 0;
                    if (vm.estado().enLinea && vm.estado().permite(NEGOCIO)) aviso(b.status, 0);
                });
            });
        }, () -> vm.ir(Pantalla.PREFERENCIAS));
    }

    private static boolean tieneUbicacion(Negocio negocio) {
        return negocio != null && negocio.latitud != null && negocio.longitud != null;
    }

    void elegirUbicacion(Negocio datos, Runnable actualizar, boolean entradaManual) {
        vista.ocultarTeclado();
        MapLibre.getInstance(vista);
        var b = DialogStoreLocationBinding.inflate(inflater);
        var mapa = new MapView(vista);
        b.mapContainer.addView(mapa);
        var dialogo = new androidx.appcompat.app.AppCompatDialog(vista);
        dialogo.supportRequestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dialogo.setContentView(b.getRoot());
        enlazarMapa(mapa);
        dialogo.show();
        var ventana = dialogo.getWindow();
        ventana.setBackgroundDrawableResource(android.R.color.transparent);
        ventana.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        ventana.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN |
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(ventana, false);
        int horizontal = b.getRoot().getPaddingLeft();
        int vertical = b.getRoot().getPaddingTop();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(b.getRoot(), (v, insets) -> {
            int tipos = androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                    | androidx.core.view.WindowInsetsCompat.Type.ime();
            var espacio = insets.getInsets(tipos);
            v.setPadding(horizontal + espacio.left, vertical + espacio.top,
                    horizontal + espacio.right, vertical + espacio.bottom);
            boolean tecladoAbierto = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
            visible(b.locationActions, !tecladoAbierto);
            visible(b.manualCoordinates, entradaManual && !tecladoAbierto);
            return androidx.core.view.WindowInsetsCompat.CONSUMED;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(b.getRoot());
        b.getRoot().requestFocus();
        b.cancel.setOnClickListener(v -> dialogo.dismiss());
        visible(b.manualCoordinates, entradaManual);
        b.manualCoordinates.setOnClickListener(v -> {
            dialogo.dismiss();
            editarCoordenadas(datos, actualizar);
        });
        var guardar = b.save;
        guardar.setEnabled(false);
        b.currentLocation.setEnabled(false);
        var buscar = Executors.newSingleThreadExecutor();
        var geocoder = new Geocoder(vista.getApplicationContext());
        var sugerencias = new ArrayList<Address>();
        var ubicacion = new CancellationSignal();
        Runnable[] pendiente = {null};
        int[] version = {0};
        var adaptador = new ArrayAdapter<String>(vista, android.R.layout.simple_dropdown_item_1line) {
            @Override public android.widget.Filter getFilter() {
                return new android.widget.Filter() {
                    @Override protected FilterResults performFiltering(CharSequence texto) {
                        return new FilterResults();
                    }
                    @Override protected void publishResults(CharSequence texto, FilterResults resultados) {}
                };
            }
        };
        b.search.setAdapter(adaptador);
        dialogo.setOnDismissListener(d -> {
            permisoUbicacion = null;
            ubicacion.cancel();
            if (pendiente[0] != null) b.search.removeCallbacks(pendiente[0]);
            buscar.shutdownNow();
        });
        mapa.addOnDidFailLoadingMapListener(e -> aviso(b.status, R.string.map_error));
        mapa.getMapAsync(map -> {
            var inicial = tieneUbicacion(datos) ? new LatLng(datos.latitud.doubleValue(), datos.longitud.doubleValue())
                    : new LatLng(-9.19, -75.0152);
            map.setCameraPosition(new CameraPosition.Builder().target(inicial).zoom(tieneUbicacion(datos) ? 16 : 5).build());
            String modo = (vista.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES ? "dark" : "liberty";
            map.setStyle(new Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + modo), style -> {
                var fuente = new GeoJsonSource("punto");
                style.addSource(fuente);
                style.addLayer(new CircleLayer("marcador", "punto").withProperties(circleRadius(9f),
                        circleColor(vista.getColor(R.color.njh_primary)), circleStrokeWidth(2f),
                        circleStrokeColor(vista.getColor(R.color.njh_surface))));
                Consumer<LatLng> marcar = punto -> {
                    fuente.setGeoJson(Point.fromLngLat(punto.getLongitude(), punto.getLatitude()));
                    guardar.setEnabled(true);
                    guardar.setOnClickListener(v -> {
                        datos.latitud = java.math.BigDecimal.valueOf(punto.getLatitude()).setScale(6, java.math.RoundingMode.HALF_UP);
                        datos.longitud = java.math.BigDecimal.valueOf(punto.getLongitude()).setScale(6, java.math.RoundingMode.HALF_UP);
                        actualizar.run();
                        dialogo.dismiss();
                    });
                };
                map.addOnMapClickListener(punto -> {
                    b.search.dismissDropDown();
                    marcar.accept(punto);
                    return true;
                });
                Consumer<LatLng> centrar = punto -> {
                    marcar.accept(punto);
                    map.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(punto, 16));
                };
                b.currentLocation.setEnabled(true);
                b.currentLocation.setOnClickListener(v -> {
                    if (tienePermisoUbicacion()) ubicar(b, ubicacion, centrar);
                    else {
                        permisoUbicacion = () -> {
                            if (!dialogo.isShowing()) return;
                            if (tienePermisoUbicacion()) ubicar(b, ubicacion, centrar);
                            else aviso(b.status, R.string.location_permission_denied);
                        };
                        solicitarUbicacion.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION});
                    }
                });
                b.search.setOnItemClickListener((parent, row, i, id) -> {
                    if (i >= sugerencias.size()) return;
                    Address lugar = sugerencias.get(i);
                    version[0]++;
                    b.search.clearFocus();
                    ((android.view.inputmethod.InputMethodManager) vista.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(b.search.getWindowToken(), 0);
                    aviso(b.status, 0);
                    centrar.accept(new LatLng(lugar.getLatitude(), lugar.getLongitude()));
                });
                b.search.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void afterTextChanged(Editable s) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (b.search.isPerformingCompletion()) return;
                        if (pendiente[0] != null) b.search.removeCallbacks(pendiente[0]);
                        int consulta = ++version[0];
                        String texto = s.toString().trim();
                        sugerencias.clear();
                        adaptador.clear();
                        b.search.dismissDropDown();
                        aviso(b.status, 0);
                        if (texto.length() < 3) return;
                        pendiente[0] = () -> buscar.execute(() -> {
                            List<Address> resultados = null;
                            try {
                                if (Geocoder.isPresent()) resultados = geocoder.getFromLocationName(texto, 5);
                            } catch (java.io.IOException | IllegalArgumentException ignored) {}
                            List<Address> lugares = resultados;
                            vista.runOnUiThread(() -> {
                                if (!dialogo.isShowing() || consulta != version[0] || !b.search.hasFocus()) return;
                                if (lugares != null) for (Address lugar : lugares) {
                                    String etiqueta = lugar.getAddressLine(0);
                                    if (etiqueta == null) etiqueta = lugar.getFeatureName();
                                    if (etiqueta == null || !lugar.hasLatitude() || !lugar.hasLongitude()) continue;
                                    sugerencias.add(lugar);
                                    adaptador.add(etiqueta);
                                }
                                if (sugerencias.isEmpty()) aviso(b.status, lugares == null
                                        ? R.string.location_search_unavailable : R.string.no_locations_found);
                                else b.search.showDropDown();
                            });
                        });
                        b.search.postDelayed(pendiente[0], 450);
                    }
                });
            });
        });
    }

    private void editarCoordenadas(Negocio datos, Runnable actualizar) {
        var b = com.example.gestion_comercial_njh.databinding.DialogCoordinatesBinding.inflate(inflater);
        if (tieneUbicacion(datos)) {
            b.latitude.setText(datos.latitud.toPlainString());
            b.longitude.setText(datos.longitud.toPlainString());
        }
        var dialogo = new com.google.android.material.dialog.MaterialAlertDialogBuilder(vista)
                .setTitle(R.string.edit_coordinates).setView(b.getRoot()).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null);
        if (tieneUbicacion(datos)) dialogo.setNeutralButton(R.string.clear_coordinates, (d, i) -> {
            datos.latitud = null;
            datos.longitud = null;
            actualizar.run();
        });
        var modal = dialogo.show();
        modal.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            var latitud = ValidacionCampos.coordenada(VistasAcceso.texto(b.latitude).replace(',', '.'), 90);
            var longitud = ValidacionCampos.coordenada(VistasAcceso.texto(b.longitude).replace(',', '.'), 180);
            var error = vista.getText(R.string.coordinates_invalid);
            b.latitudeField.setError(latitud == null ? error : null);
            b.longitudeField.setError(longitud == null ? error : null);
            if (latitud == null || longitud == null) return;
            datos.latitud = latitud;
            datos.longitud = longitud;
            actualizar.run();
            modal.dismiss();
        });
    }

    private boolean tienePermisoUbicacion() {
        return vista.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                vista.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void ubicar(DialogStoreLocationBinding b, CancellationSignal cancelacion, Consumer<LatLng> centrar) {
        var gestor = vista.getSystemService(LocationManager.class);
        b.currentLocation.setEnabled(false);
        aviso(b.status, 0);
        var proveedores = gestor.getProviders(true);
        boolean exacta = vista.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        String proveedor = proveedores.contains(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER
                : exacta && proveedores.contains(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : null;
        if (proveedor != null) {
            try {
                LocationManagerCompat.getCurrentLocation(gestor, proveedor, cancelacion, vista::runOnUiThread, posicion -> {
                    if (cancelacion.isCanceled()) return;
                    b.currentLocation.setEnabled(true);
                    if (posicion == null) aviso(b.status, R.string.location_unavailable);
                    else centrar.accept(new LatLng(posicion.getLatitude(), posicion.getLongitude()));
                });
                return;
            } catch (SecurityException | IllegalArgumentException ignored) {}
        }
        b.currentLocation.setEnabled(true);
        aviso(b.status, R.string.location_unavailable);
    }

    private void enlazarMapa(MapView map) {
        map.onCreate(null);
        var ciclo = new DefaultLifecycleObserver() {
            @Override public void onStart(@NonNull LifecycleOwner owner) { map.onStart(); }
            @Override public void onResume(@NonNull LifecycleOwner owner) { map.onResume(); }
            @Override public void onPause(@NonNull LifecycleOwner owner) { map.onPause(); }
            @Override public void onStop(@NonNull LifecycleOwner owner) { map.onStop(); }
        };
        vista.getLifecycle().addObserver(ciclo);
        map.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {}
            @Override public void onViewDetachedFromWindow(@NonNull View v) {
                var estado = vista.getLifecycle().getCurrentState();
                vista.getLifecycle().removeObserver(ciclo);
                if (estado.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) map.onPause();
                if (estado.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) map.onStop();
                map.onDestroy();
                v.removeOnAttachStateChangeListener(this);
            }
        });
    }

    private int estado(boolean disponible, int carga) {
        var e = vm.estado();
        return !e.enLinea ? R.string.online_required : !disponible ? R.string.no_access :
                e.ocupado ? carga : error(e.error);
    }

    private void fila(LinearLayout grupo, String titulo, String subtitulo, Runnable accion) {
        var fila = RowMovementBinding.inflate(inflater, grupo, false);
        fila.summary.setText(titulo);
        fila.state.setText(subtitulo);
        if (accion != null) fila.getRoot().setOnClickListener(v -> accion.run());
        else { fila.getRoot().setClickable(false); fila.getRoot().setFocusable(false); }
        grupo.addView(fila.getRoot());
    }

    private String descripcionMovimiento(Confirmado movimiento) {
        String detalle = vista.getString(R.string.movement_summary,
                vista.getText(etiqueta(Concepto.valueOf(movimiento.codigoConcepto))), movimiento.cantidad);
        return detalle + "\n" + fecha(movimiento.confirmadoEnUtc);
    }

    private String referencia(Evento evento) { return vista.getString(R.string.audit_reference, auditoria(evento.recurso), evento.idRecurso); }
    private static String auditoria(String codigo) { return codigo.replace('_', ' '); }

    private void elegirFecha(String previa, Consumer<String> fijar) {
        vista.ocultarTeclado();
        LocalDate fecha = previa == null ? LocalDate.now() : LocalDate.parse(previa);
        new DatePickerDialog(vista, (p, anio, mes, dia) -> fijar.accept(LocalDate.of(anio, mes + 1, dia).toString()),
                fecha.getYear(), fecha.getMonthValue() - 1, fecha.getDayOfMonth()).show();
    }

    private void ponerFechas(ScreenReportsBinding b, String[] fechas) {
        aviso(b.filterError, 0);
        b.from.setText(fechas[0] == null ? vista.getText(R.string.from_date) :
                vista.getString(R.string.date_value, vista.getText(R.string.from_date), fechas[0]));
        b.to.setText(fechas[1] == null ? vista.getText(R.string.to_date) :
                vista.getString(R.string.date_value, vista.getText(R.string.to_date), fechas[1]));
    }
}
