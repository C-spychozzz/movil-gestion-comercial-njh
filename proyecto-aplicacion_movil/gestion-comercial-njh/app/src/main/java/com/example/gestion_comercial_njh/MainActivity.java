package com.example.gestion_comercial_njh;

import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.FrameLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.ViewModelProvider;
import androidx.work.WorkManager;

import com.example.gestion_comercial_njh.data.SincronizarWorker;
import com.example.gestion_comercial_njh.databinding.ActivityMainBinding;
import com.example.gestion_comercial_njh.databinding.DrawerHeaderBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import static com.example.gestion_comercial_njh.InventarioViewModel.Pantalla;
import static com.example.gestion_comercial_njh.data.Contrato.*;

public final class MainActivity extends AppCompatActivity {
    private ActivityMainBinding binding;
    private DrawerHeaderBinding header;
    private Pantalla actual;
    private Runnable actualizar = () -> {};
    private Runnable volver = () -> {};
    InventarioViewModel vm;
    private VistasAcceso acceso;
    private VistasInventario inventario;
    private VistasConsultas consultas;
    private VistasGestion gestion;
    private ActivityResultLauncher<String[]> seleccionarImagen;
    private ActivityResultLauncher<String[]> seleccionarImagotipo;
    private String imagenMarcaCargada;
    private android.graphics.Bitmap bitmapMarca;
    private Preferencias preferencias;
    private boolean panelFijo;
    private boolean dosPaneles;
    private FrameLayout contenedor;
    private Runnable actualizarCatalogo = () -> {};
    private String menuVisible = "";
    private ConnectivityManager conectividad;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String cuentaEnUso;
    private long ultimoUso;
    private final Runnable verificarInactividad = this::programarInactividad;
    private final Runnable revisarCorreo = new Runnable() {
        @Override public void run() {
            vm.revisarVerificacion();
            handler.removeCallbacks(this);
            if (vm.esperandoVerificacion()) handler.postDelayed(this, 5000);
        }
    };
    private final Runnable vigencia = new Runnable() {
        @Override public void run() {
            if (!vm.estado().enLinea) {
                vm.reintentarInicio();
                vm.recargarCopia();
            }
            handler.postDelayed(this, 30000);
        }
    };
    private final Runnable actualizarVista = new Runnable() {
        @Override public void run() {
            vm.actualizarVistaActiva();
            handler.postDelayed(this, 5000);
        }
    };
    private final ConnectivityManager.NetworkCallback red = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(@NonNull Network network) { runOnUiThread(() -> vm.conexion(true)); }
        @Override public void onLost(@NonNull Network network) {
            runOnUiThread(() -> vm.conexion(conectividad.getActiveNetwork() != null));
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        preferencias = new Preferencias(getApplicationContext());
        getDelegate().setLocalNightMode(preferencias.modoNocturno());
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        panelFijo = binding.drawerPanel.getRoot().getParent() != binding.drawer;
        dosPaneles = binding.detailPane != null &&
                getResources().getDisplayMetrics().widthPixels >= getResources().getDimensionPixelSize(R.dimen.catalog_detail_min_width);
        contenedor = binding.body;
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets area = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() |
                    WindowInsetsCompat.Type.ime());
            // DrawerLayout places its children using margins; padding the drawer does not resize the forms.
            binding.contentArea.setPadding(area.left, area.top, area.right, area.bottom);
            if (!panelFijo) {
                var barras = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                binding.drawerPanel.getRoot().setPadding(barras.left, barras.top, barras.right, barras.bottom);
            }
            return WindowInsetsCompat.CONSUMED;
        });
        header = DrawerHeaderBinding.bind(binding.drawerPanel.navigation.getHeaderView(0));
        visible(binding.drawerPanel.close, !panelFijo);
        binding.drawerPanel.close.setOnClickListener(v -> binding.drawer.closeDrawer(GravityCompat.START));
        if (!panelFijo) binding.drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override public void onDrawerOpened(@NonNull View drawerView) {
                ocultarTeclado();
                View item = binding.drawerPanel.navigation.findViewById(idDestino(vm.estado().destino));
                if (item == null || !item.requestFocus()) binding.drawerPanel.close.requestFocus();
            }
            @Override public void onDrawerClosed(@NonNull View drawerView) { binding.toolbar.requestFocus(); }
        });
        binding.drawerPanel.logout.setOnClickListener(v -> {
            cerrarPanel();
            vm.cerrar();
        });
        vm = new ViewModelProvider(this).get(InventarioViewModel.class);
        seleccionarImagen = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (vm.estado().pantalla == Pantalla.IMAGENES) vm.seleccionarImagen(uri);
        });
        seleccionarImagotipo = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            var e = vm.estado();
            if (uri == null || (e.pantalla != Pantalla.NEGOCIO_INICIAL && e.pantalla != Pantalla.NEGOCIO)) return;
            try {
                getContentResolver().takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (cargarImagotipo(uri.toString()) == null) throw new IllegalArgumentException();
                e.imagotipoBorrador = uri.toString();
                vm.emitir();
            } catch (SecurityException | IllegalArgumentException ex) {
                android.widget.Toast.makeText(this, R.string.business_mark_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        boolean oscuro = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (BuildConfig.DEBUG) {
            var reinicio = new android.widget.FrameLayout(this);
            int lado = getResources().getDimensionPixelSize(R.dimen.touch);
            reinicio.setLayoutParams(new androidx.appcompat.widget.Toolbar.LayoutParams(lado, lado));
            reinicio.setContentDescription(getString(R.string.debug_reset_title));
            reinicio.setOnLongClickListener(v -> {
                confirmarReinicio();
                return true;
            });
            binding.toolbar.getMenu().add(R.string.debug_reset_title).setActionView(reinicio)
                    .setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
        }
        binding.toolbar.getMenu().add(oscuro ? R.string.use_light_mode : R.string.use_dark_mode)
                .setIcon(oscuro ? R.drawable.njh_theme_sun : R.drawable.njh_theme_moon)
                .setOnMenuItemClickListener(item -> {
                    var contrasena = binding.body.<android.widget.EditText>findViewById(R.id.password);
                    if (contrasena != null && contrasena.isShown())
                        vm.conservarClaveParaTema(actual, contrasena);
                    preferencias.tema(!oscuro);
                    getDelegate().setLocalNightMode(preferencias.modoNocturno());
                    return true;
                }).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
        binding.toolbar.setVisibility(View.VISIBLE);
        preferencias.cargar(this, vm);
        acceso = new VistasAcceso(this);
        inventario = new VistasInventario(this, preferencias);
        consultas = new VistasConsultas(this);
        gestion = new VistasGestion(this);
        vm.cambios().observe(this, this::renderizar);
        WorkManager.getInstance(this).getWorkInfosByTagLiveData(SincronizarWorker.TAG)
                .observe(this, trabajos -> vm.recargarCopia());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (!panelFijo && binding.drawer.isDrawerOpen(GravityCompat.START)) cerrarPanel();
                else if (actual == Pantalla.ACCESO || principal(actual)) finish();
                else volver.run();
            }
        });
        conectividad = getSystemService(ConnectivityManager.class);
        vm.iniciar();
    }

    @Override protected void onStart() {
        super.onStart();
        if (BuildConfig.MODO_LOCAL) {
            vm.conexion(true);
        } else {
            conectividad.registerDefaultNetworkCallback(red);
            vm.conexion(conectividad.getActiveNetwork() != null);
        }
        vm.recargarCopia();
        handler.postDelayed(vigencia, 30000);
    }

    @Override protected void onStop() {
        if (!BuildConfig.MODO_LOCAL) conectividad.unregisterNetworkCallback(red);
        handler.removeCallbacks(vigencia);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        revisarCorreo.run();
        handler.postDelayed(actualizarVista, 5000);
        programarInactividad();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(revisarCorreo);
        handler.removeCallbacks(actualizarVista);
        handler.removeCallbacks(verificarInactividad);
        if (cuentaEnUso != null) tiemposSesion().edit().putLong(cuentaEnUso, ultimoUso).apply();
        super.onPause();
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        if (cuentaEnUso == null) return;
        long ahora = System.currentTimeMillis();
        if (VigenciaSesion.restante(ultimoUso, ahora) > 0) ultimoUso = ahora;
        else programarInactividad();
    }

    private android.content.SharedPreferences tiemposSesion() {
        return getSharedPreferences("njh_vigencia_sesion", MODE_PRIVATE);
    }

    private void programarInactividad() {
        handler.removeCallbacks(verificarInactividad);
        if (cuentaEnUso == null) return;
        long restante = VigenciaSesion.restante(ultimoUso, System.currentTimeMillis());
        if (restante > 0) handler.postDelayed(verificarInactividad, restante);
        else if (vm.estado().ocupado) handler.postDelayed(verificarInactividad, 1000);
        else {
            ocultarTeclado();
            vm.cerrarInactivo();
        }
    }

    @Override protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        if (actual == null) renderizar(vm.estado());
        super.onRestoreInstanceState(savedInstanceState);
        vm.restaurarClaveTrasTema(actual, binding.body.findViewById(R.id.password));
    }

    @Override protected void onDestroy() {
        if (inventario != null) inventario.cerrar();
        super.onDestroy();
    }

    private void renderizar(InventarioViewModel.Estado estado) {
        String uid = estado.acceso != null && estado.acceso.activo() ? estado.acceso.uid : null;
        if (!java.util.Objects.equals(cuentaEnUso, uid)) {
            if (cuentaEnUso != null) tiemposSesion().edit().remove(cuentaEnUso).apply();
            cuentaEnUso = uid;
            handler.removeCallbacks(verificarInactividad);
            if (uid != null) {
                ultimoUso = tiemposSesion().getLong(uid, System.currentTimeMillis());
                tiemposSesion().edit().putLong(uid, ultimoUso).apply();
                if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                    handler.post(verificarInactividad);
            }
        }
        handler.removeCallbacks(revisarCorreo);
        if (vm.esperandoVerificacion() && getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
            handler.postDelayed(revisarCorreo, 5000);
        if (actual != estado.pantalla) {
            Pantalla anterior = actual;
            if (anterior != null) ocultarTeclado();
            actual = estado.pantalla;
            boolean detalleDoble = dosPaneles && actual == Pantalla.PRODUCTO;
            contenedor = binding.body;
            if (binding.detailPane != null) {
                binding.detailPane.removeAllViews();
                visible(binding.detailPane, detalleDoble);
            }
            if (detalleDoble) {
                if (anterior != Pantalla.CATALOGO) {
                    binding.body.removeAllViews();
                    inventario.catalogo();
                }
                actualizarCatalogo = actualizar;
                contenedor = binding.detailPane;
                inventario.producto();
            } else {
                actualizarCatalogo = () -> {};
                binding.body.removeAllViews();
                switch (actual) {
                case ACCESO: acceso.login(); break;
                case PROPIETARIO: acceso.propietario(); break;
                case ROLES: acceso.roles(); break;
                case NEGOCIO_INICIAL: acceso.negocioInicial(consultas); break;
                case COMPLETO: acceso.completo(); break;
                case ESTADO: acceso.estado(); break;
                case CATALOGO: inventario.catalogo(); break;
                case VENTAS: new VistasVentas(this, vm).mostrar(); break;
                case PRODUCTO: inventario.producto(); break;
                case MOVIMIENTO: inventario.movimiento(); break;
                case RESULTADO: inventario.resultado(); break;
                case KARDEX: inventario.kardex(); break;
                case NUEVO: inventario.nuevo(); break;
                case PREFERENCIAS: inventario.preferencias(); break;
                case TRABAJADORES: inventario.trabajadores(); break;
                case DASHBOARD: consultas.dashboard(); break;
                case REPORTES: consultas.reportes(); break;
                case AUDITORIA: consultas.auditoria(); break;
                case EVENTO: consultas.evento(); break;
                case NEGOCIO: acceso.editarNegocio(consultas); break;
                case MAPA: consultas.mapa(); break;
                case GESTION_CATALOGO: gestion.catalogo(); break;
                case IMAGENES: gestion.imagenes(); break;
                case DESTINO: inventario.destino(); break;
                }
            }
        }
        panel(estado);
        int paso;
        switch (estado.pantalla) {
            case PROPIETARIO: paso = estado.registroTrabajador ? 0 : estado.verificarCorreo ? 2 : 1; break;
            case ACCESO: paso = "CONFIGURACION_PENDIENTE".equals(estado.inicio) ? 2 : 0; break;
            case ROLES: paso = 3; break;
            case NEGOCIO_INICIAL: paso = 4; break;
            case COMPLETO: paso = 5; break;
            default: paso = 0;
        }
        visible(binding.setupSteps.getRoot(), paso != 0);
        if (paso != 0) {
            binding.setupSteps.step.setText(getString(R.string.setup_step, paso));
            binding.setupSteps.progress.setProgress(paso);
        }
        actualizarCatalogo.run();
        actualizar.run();
    }

    void mostrar(View vista, Runnable refrescar, Runnable atras) {
        contenedor.addView(vista);
        actualizar = refrescar;
        volver = atras;
    }

    private void panel(InventarioViewModel.Estado e) {
        boolean visible = e.acceso != null && e.acceso.activo() && actual != Pantalla.COMPLETO;
        if (panelFijo) visible(binding.drawerPanel.getRoot(), visible);
        else binding.drawer.setDrawerLockMode(visible && principal(actual) ? DrawerLayout.LOCK_MODE_UNLOCKED : DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        if (!visible) {
            binding.toolbar.setTitle(null);
            binding.toolbar.setNavigationIcon(null);
            binding.drawerPanel.navigation.getMenu().clear();
            menuVisible = "";
            return;
        }
        boolean principal = principal(actual);
        binding.toolbar.setTitle(titulo(e));
        if (principal && panelFijo) binding.toolbar.setNavigationIcon(null);
        else binding.toolbar.setNavigationIcon(principal ? R.drawable.njh_menu : R.drawable.njh_arrow_back);
        binding.toolbar.setNavigationContentDescription(principal ? R.string.open_menu : R.string.back);
        binding.toolbar.setNavigationOnClickListener(v -> {
            if (principal && !panelFijo) {
                ocultarTeclado();
                binding.drawer.openDrawer(GravityCompat.START);
            } else volver.run();
        });
        header.role.setText(e.acceso.roles.isEmpty() ? "" : nombreRol(e.acceso.roles.get(0)));
        String negocio = e.copia != null && e.copia.negocio != null ? e.copia.negocio.nombreComercial : nombreMarca();
        visible(header.brand.getRoot(), negocio != null && !negocio.isEmpty());
        header.brand.businessName.setText(negocio);
        cargarMarcaRecortada(header.brand.mark);
        var clave = new StringBuilder();
        for (Opcion o : e.acceso.opcionesMenu)
            clave.append(':').append(o.codigo).append(o.requiereConexion);
        var navegacion = binding.drawerPanel.navigation;
        if (!menuVisible.contentEquals(clave)) {
            menuVisible = clave.toString();
            actualizarOpciones(e);
        }
        int seleccionado = idDestino(e.destino);
        if (navegacion.getMenu().findItem(seleccionado) != null) navegacion.setCheckedItem(seleccionado);
    }

    private void actualizarOpciones(InventarioViewModel.Estado e) {
        var menu = binding.drawerPanel.navigation.getMenu();
        menu.clear();
        for (Opcion o : e.acceso.opcionesMenu) {
            int id = idDestino(o.codigo);
            if (id == View.NO_ID) continue;
            var item = menu.add(0, id, o.orden, tituloDestino(o.codigo));
            item.setIcon(iconoDestino(id));
            item.setCheckable(true);
            item.setOnMenuItemClickListener(i -> {
                cerrarPanel();
                if (!o.codigo.equals(vm.estado().destino) || !principal(actual)) vm.destino(o.codigo);
                return true;
            });
        }
    }

    private static int iconoDestino(int id) {
        if (id == R.id.dashboard) return R.drawable.njh_dashboard;
        if (id == R.id.sales) return R.drawable.njh_outbound;
        if (id == R.id.reports) return R.drawable.njh_bar_chart;
        if (id == R.id.users) return R.drawable.njh_group;
        if (id == R.id.audit) return R.drawable.njh_fact_check;
        if (id == R.id.settings) return R.drawable.njh_settings;
        return R.drawable.njh_inventory_2;
    }

    private void cerrarPanel() {
        if (!panelFijo) binding.drawer.closeDrawer(GravityCompat.START);
    }

    void ocultarTeclado() {
        if (getCurrentFocus() instanceof android.widget.EditText) getCurrentFocus().clearFocus();
        androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .hide(WindowInsetsCompat.Type.ime());
    }

    private boolean principal(Pantalla p) {
        return p == Pantalla.CATALOGO || p == Pantalla.PREFERENCIAS || p == Pantalla.DESTINO || p == Pantalla.TRABAJADORES ||
                p == Pantalla.DASHBOARD || p == Pantalla.REPORTES || p == Pantalla.AUDITORIA || p == Pantalla.VENTAS;
    }

    private int titulo(InventarioViewModel.Estado e) {
        switch (actual) {
            case PRODUCTO: return R.string.product_detail;
            case MOVIMIENTO: return R.string.register_movement;
            case RESULTADO: return R.string.result;
            case KARDEX: return R.string.kardex;
            case NUEVO: return e.editar == null ? R.string.new_product : R.string.edit_product;
            case GESTION_CATALOGO: return R.string.manage_catalog;
            case IMAGENES: return R.string.product_images;
            case EVENTO: return R.string.audit_event;
            case NEGOCIO: return R.string.edit_business;
            case MAPA: return R.string.store_location;
            default: return tituloDestino(e.destino);
        }
    }

    void seleccionarImagen() {
        ocultarTeclado();
        seleccionarImagen.launch(new String[]{"image/png", "image/jpeg", "image/webp"});
    }

    void seleccionarImagotipo() {
        ocultarTeclado();
        seleccionarImagotipo.launch(new String[]{"image/png", "image/jpeg", "image/webp"});
    }

    private android.content.SharedPreferences marca() { return getSharedPreferences("njh_marca", MODE_PRIVATE); }
    String nombreMarca() { return marca().getString("nombre", ""); }
    String imagotipoGuardado() { return marca().getString("imagotipo", null); }

    void guardarMarca(String nombre, String imagotipo) {
        marca().edit().putString("nombre", nombre).putString("imagotipo", imagotipo).apply();
    }

    private void confirmarReinicio() {
        String[] opciones = {getString(R.string.debug_reset_device), getString(R.string.debug_reset_api)};
        new MaterialAlertDialogBuilder(this).setTitle(R.string.debug_reset_title).setItems(opciones, (d, i) -> {
            if (i == 0) new MaterialAlertDialogBuilder(this).setMessage(R.string.debug_reset_device_confirm)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.debug_reset_action, (a, b) -> {
                        var gestor = getSystemService(android.app.ActivityManager.class);
                        if (!gestor.clearApplicationUserData())
                            android.widget.Toast.makeText(this, R.string.debug_reset_unavailable, android.widget.Toast.LENGTH_SHORT).show();
                    }).show();
            else confirmarReinicioApi();
        }).setNegativeButton(R.string.cancel, null).show();
    }

    private void confirmarReinicioApi() {
        var e = vm.estado();
        if (e.ocupado) return;
        if (e.acceso == null || !e.acceso.esPropietarioInicial) {
            android.widget.Toast.makeText(this, R.string.debug_reset_sign_in, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(this).setTitle(R.string.debug_reset_title)
                .setMessage(BuildConfig.MODO_LOCAL ? R.string.debug_reset_local_confirm : R.string.debug_reset_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.debug_reset_action, (d, w) -> vm.reiniciarPruebas(() -> {
                    marca().edit().clear().apply();
                    imagenMarcaCargada = null;
                    bitmapMarca = null;
                    if (BuildConfig.MODO_LOCAL) getSystemService(android.app.ActivityManager.class).clearApplicationUserData();
                }, codigo -> {
                    int mensaje = "REINICIO_DATOS_PROTEGIDOS".equals(codigo) ? R.string.debug_reset_protected
                            : "REINICIO_FIREBASE_REINTENTAR".equals(codigo) ? R.string.debug_reset_auth
                            : R.string.debug_reset_unavailable;
                    new MaterialAlertDialogBuilder(this).setMessage(mensaje)
                            .setPositiveButton(android.R.string.ok, null).show();
                })).show();
    }

    void mostrarMarca(com.example.gestion_comercial_njh.databinding.BrandSignatureBinding marca, String nombre) {
        visible(marca.getRoot(), nombre != null && !nombre.isEmpty());
        marca.businessName.setText(nombre);
        cargarMarcaRecortada(marca.mark);
    }

    private void cargarMarcaRecortada(android.widget.ImageView imagen) {
        var bitmap = cargarImagotipo(imagotipoGuardado());
        if (bitmap != fuenteMarcaPanel) {
            fuenteMarcaPanel = bitmap;
            marcaPanel = recortarMargenTransparente(bitmap);
        }
        imagen.setImageBitmap(marcaPanel);
        visible(imagen, marcaPanel != null);
    }

    void mostrarImagotipo(android.widget.ImageView imagen, String uri) {
        var bitmap = cargarImagotipo(uri);
        imagen.setImageBitmap(bitmap);
        visible(imagen, bitmap != null);
    }

    private android.graphics.Bitmap cargarImagotipo(String uri) {
        if (uri == null) return null;
        if (uri.equals(imagenMarcaCargada)) return bitmapMarca;
        var imagen = leerImagotipo(uri, 768);
        if (imagen != null) {
            imagenMarcaCargada = uri;
            bitmapMarca = imagen;
        }
        return imagen;
    }

    private android.graphics.Bitmap fuenteMarcaPanel, marcaPanel;

    private static android.graphics.Bitmap recortarMargenTransparente(android.graphics.Bitmap imagen) {
        if (imagen == null || !imagen.hasAlpha()) return imagen;
        int ancho = imagen.getWidth(), alto = imagen.getHeight();
        int izquierda = ancho, arriba = alto, derecha = -1, abajo = -1;
        int[] fila = new int[ancho];
        for (int y = 0; y < alto; y++) {
            imagen.getPixels(fila, 0, ancho, 0, y, ancho, 1);
            for (int x = 0; x < ancho; x++) {
                if ((fila[x] >>> 24) == 0) continue;
                izquierda = Math.min(izquierda, x);
                derecha = Math.max(derecha, x);
                arriba = Math.min(arriba, y);
                abajo = y;
            }
        }
        return derecha < izquierda ? imagen : android.graphics.Bitmap.createBitmap(imagen, izquierda, arriba,
                derecha - izquierda + 1, abajo - arriba + 1);
    }

    void abrirImagotipo(String uri) {
        if (uri == null) return;
        ocultarTeclado();
        var bitmap = leerImagotipo(uri, 2048);
        if (bitmap == null) {
            android.widget.Toast.makeText(this, R.string.business_mark_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        var imagen = new ImagenAmpliable(this, bitmap);
        imagen.setContentDescription(getString(R.string.business_image));
        var visor = new androidx.appcompat.app.AppCompatDialog(this);
        visor.supportRequestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        var fondo = new android.widget.FrameLayout(this);
        fondo.setBackgroundColor(android.graphics.Color.BLACK);
        fondo.addView(imagen, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        visor.setContentView(fondo);
        visor.show();
        var ventana = visor.getWindow();
        ventana.setBackgroundDrawableResource(android.R.color.black);
        ventana.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(ventana, false);
        var barras = androidx.core.view.WindowCompat.getInsetsController(ventana, fondo);
        barras.setAppearanceLightStatusBars(false);
        barras.setAppearanceLightNavigationBars(false);
        ViewCompat.setOnApplyWindowInsetsListener(fondo, (v, insets) -> {
            var margenes = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(margenes.left, margenes.top, margenes.right, margenes.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(fondo);
    }

    private android.graphics.Bitmap leerImagotipo(String uri, int maximo) {
        try {
            var source = android.graphics.ImageDecoder.createSource(getContentResolver(), android.net.Uri.parse(uri));
            return android.graphics.ImageDecoder.decodeBitmap(source, (decoder, info, origen) -> {
                // El recorte del margen transparente lee los píxeles del imagotipo.
                decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                var size = info.getSize();
                double escala = Math.min(1, (double) maximo / Math.max(size.getWidth(), size.getHeight()));
                decoder.setTargetSize(Math.max(1, (int) (size.getWidth() * escala)),
                        Math.max(1, (int) (size.getHeight() * escala)));
            });
        } catch (java.io.IOException | SecurityException | IllegalArgumentException ex) {
            return null;
        }
    }

    static int tituloDestino(String codigo) {
        switch (codigo) {
            case "DASHBOARD": return R.string.dashboard;
            case "VENTAS": return R.string.sales;
            case "REPORTES": return R.string.reports;
            case "USUARIOS": return R.string.users;
            case "AUDITORIA": return R.string.audit;
            case "CONFIGURACION": return R.string.settings;
            default: return R.string.inventory;
        }
    }

    private static int idDestino(String codigo) {
        switch (codigo) {
            case "DASHBOARD": return R.id.dashboard;
            case "VENTAS": return R.id.sales;
            case "INVENTARIO": return R.id.inventory;
            case "REPORTES": return R.id.reports;
            case "USUARIOS": return R.id.users;
            case "AUDITORIA": return R.id.audit;
            case "CONFIGURACION": return R.id.settings;
            default: return View.NO_ID;
        }
    }

    String nombreRol(String codigo) {
        return "JEFE_ALMACEN".equals(codigo) ? "JEFE DE ALMACÉN" : codigo;
    }

    static int etiquetaRol(String codigo) {
        switch (codigo) {
            case "ADMINISTRADOR": return R.string.administrator;
            case "JEFE_ALMACEN": return R.string.warehouse_lead;
            case "VENDEDOR": return R.string.seller;
            default: return R.string.preview_owner;
        }
    }

    static void visible(View v, boolean ver) { v.setVisibility(ver ? View.VISIBLE : View.GONE); }

    void abrirPdf(String url) {
        ocultarTeclado();
        if (url != null && com.example.gestion_comercial_njh.data.InventarioRepository.archivoAutorizado(okhttp3.HttpUrl.parse(url))) {
            var uri = android.net.Uri.parse(url);
            try {
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, uri));
                return;
            } catch (android.content.ActivityNotFoundException ignored) { }
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setMessage(R.string.report_pdf_unavailable)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    static void aviso(TextView vista, int mensaje) {
        visible(vista, mensaje != 0);
        if (mensaje != 0 && !vista.getText().equals(vista.getContext().getText(mensaje))) vista.setText(mensaje);
    }

    static int error(String codigo) {
        if (codigo == null) return 0;
        switch (codigo) {
            case "FIREBASE_SIN_CONFIGURAR": return R.string.firebase_missing;
            case "VALIDAR":
            case "SIN_CONEXION": return R.string.validate_online;
            case "CORREO_PROPIETARIO_NO_AUTORIZADO": return R.string.owner_email_required;
            case "PERMISO_INSUFICIENTE": return R.string.no_access;
            case "DATOS_INVALIDOS": return R.string.invalid_input;
            case "ERROR_EMAIL_ALREADY_IN_USE": return R.string.firebase_registered;
            case "ERROR_WRONG_PASSWORD":
            case "ERROR_INVALID_CREDENTIAL":
            case "ERROR_INVALID_EMAIL": return R.string.invalid_login;
            case "ERROR_LOCAL": return R.string.local_error;
            case "ATRIBUTOS_INVALIDOS": return R.string.invalid_attributes;
            case "ATRIBUTO_CON_VALORES": return R.string.attribute_in_use;
            case "PRODUCTOS_SIN_ATRIBUTO": return R.string.products_need_attribute;
            case "CATEGORIA_CON_PRODUCTOS_ACTIVOS": return R.string.category_has_products;
            case "IMAGEN_INVALIDA": return R.string.image_invalid;
            case "IMAGENES_NO_CONFIGURADAS": return R.string.images_unconfigured;
            case "ALMACENAMIENTO_NO_DISPONIBLE": return R.string.images_unavailable;
            case "LIMITE_IMAGENES": return R.string.images_limit;
            default: return R.string.request_failed;
        }
    }
}
