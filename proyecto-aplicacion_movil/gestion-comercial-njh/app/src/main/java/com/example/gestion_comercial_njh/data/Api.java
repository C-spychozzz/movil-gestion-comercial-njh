package com.example.gestion_comercial_njh.data;

import com.google.gson.JsonObject;
import java.util.List;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.DELETE;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;
import retrofit2.http.Multipart;
import retrofit2.http.Part;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import static com.example.gestion_comercial_njh.data.Contrato.*;

interface Api {
    @GET("api/v1/configuracion/inicial/estado") Call<EstadoInicial> estado();
    @POST("api/v1/local/sesion") Call<JsonObject> sesionLocal(@Body JsonObject entrada);
    @POST("api/v1/local/registro") Call<JsonObject> registroLocal(@Body JsonObject entrada);
    @POST("api/v1/depuracion/reinicio") Call<EstadoInicial> reiniciarPruebas(@Header("Authorization") String token);
    @GET("api/v1/me") Call<Acceso> acceso(@Header("Authorization") String token);
    @POST("api/v1/configuracion/inicial/propietario") Call<JsonObject> vincular(@Header("Authorization") String token, @Body Vinculo nombre);
    @GET("api/v1/ventas/metodos-pago") Call<List<MetodoPago>> metodosPago(@Header("Authorization") String token);
    @GET("api/v1/ventas/{venta}") Call<Venta> consultarVenta(@Header("Authorization") String token, @Path("venta") int venta);
    @POST("api/v1/ventas") Call<Venta> registrarVenta(@Header("Authorization") String token, @Body NuevaVenta venta);
    @POST("api/v1/ventas/{venta}/boleta-beta") Call<BoletaBeta> prepararBoleta(@Header("Authorization") String token, @Path("venta") int venta);
    @GET("api/v1/ventas/{venta}/boleta-beta/{boleta}/pdf") Call<EnlacePdf> urlBoleta(@Header("Authorization") String token,
            @Path("venta") int venta, @Path("boleta") long boleta);
    @POST("api/v1/ventas/{venta}/boleta-beta/{boleta}/procesar") Call<BoletaBeta> procesarBoleta(@Header("Authorization") String token,
            @Path("venta") int venta, @Path("boleta") long boleta);
    @POST("api/v1/reportes/pdf") Call<ReportePdf> generarPdf(@Header("Authorization") String token, @Body SolicitudReportePdf solicitud);
    @GET("api/v1/reportes/pdf/{id}/url") Call<EnlacePdf> urlReportePdf(@Header("Authorization") String token, @Path("id") long id);
    @POST("api/v1/usuarios/registro") Call<JsonObject> registrarTrabajador(@Header("Authorization") String token, @Body Vinculo nombre);
    @GET("api/v1/configuracion/inicial/roles") Call<List<Rol>> roles(@Header("Authorization") String token);
    @GET("api/v1/roles/permisos") Call<RolesEditables> rolesEditables(@Header("Authorization") String token);
    @PUT("api/v1/roles/{codigo}/permisos") Call<Rol> editarRol(@Header("Authorization") String token, @Path("codigo") String codigo,
            @Body Rol seleccion);
    @POST("api/v1/configuracion/inicial") Call<JsonObject> configurar(@Header("Authorization") String token, @Body Configuracion configuracion);
    @GET("api/v1/catalogo") Call<Catalogo> catalogo(@Header("Authorization") String token, @Header("If-None-Match") String etag);
    @GET("api/v1/negocio") Call<Negocio> negocio(@Header("Authorization") String token);
    @PUT("api/v1/negocio") Call<Negocio> editarNegocio(@Header("Authorization") String token, @Body Negocio negocio);
    @GET("api/v1/dashboard") Call<Dashboard> dashboard(@Header("Authorization") String token);
    @GET("api/v1/reportes/stock") Call<EstadoStock> reporteStock(@Header("Authorization") String token,
            @Query("producto") Long producto, @Query("cursor") Long cursor);
    @GET("api/v1/reportes/movimientos") Call<Historial> reporteMovimientos(@Header("Authorization") String token,
            @Query("producto") Long producto, @Query("desde") String desde, @Query("hasta") String hasta, @Query("cursor") Long cursor);
    @GET("api/v1/auditoria") Call<Eventos> eventos(@Header("Authorization") String token, @Query("cursor") Long cursor);
    @GET("api/v1/auditoria/{id}") Call<Evento> evento(@Header("Authorization") String token, @Path("id") long id);
    @GET("api/v1/categorias") Call<List<Categoria>> categorias(@Header("Authorization") String token);
    @GET("api/v1/catalogo/gestion") Call<GestionCatalogo> gestionCatalogo(@Header("Authorization") String token);
    @GET("api/v1/productos/{id}/detalle") Call<Detalle> detalle(@Header("Authorization") String token, @Path("id") long id);
    @PUT("api/v1/productos/{id}") Call<JsonObject> editarProducto(@Header("Authorization") String token, @Path("id") long id, @Body AltaProducto datos);
    @PUT("api/v1/productos/{id}/estado") Call<JsonObject> estadoProducto(@Header("Authorization") String token, @Path("id") long id, @Body JsonObject estado);
    @PUT("api/v1/categorias/{id}/estado") Call<JsonObject> estadoCategoria(@Header("Authorization") String token, @Path("id") int id, @Body JsonObject estado);
    @PUT("api/v1/categorias/{id}") Call<JsonObject> editarCategoria(@Header("Authorization") String token, @Path("id") int id, @Body Categoria datos);
    @POST("api/v1/atributos") Call<Atributo> crearAtributo(@Header("Authorization") String token, @Body Atributo datos);
    @PUT("api/v1/atributos/{id}") Call<Atributo> editarAtributo(@Header("Authorization") String token, @Path("id") int id, @Body Atributo datos);
    @PUT("api/v1/categorias/{id}/atributos/{atributo}") Call<JsonObject> asignarAtributo(
            @Header("Authorization") String token, @Path("id") int id, @Path("atributo") int atributo, @Body JsonObject datos);
    @DELETE("api/v1/categorias/{id}/atributos/{atributo}") Call<JsonObject> retirarAtributo(
            @Header("Authorization") String token, @Path("id") int id, @Path("atributo") int atributo);
    @GET("api/v1/productos/{id}/imagenes") Call<List<Imagen>> imagenes(@Header("Authorization") String token, @Path("id") long id);
    @GET("api/v1/productos/{id}/imagenes/{imagen}/url") Call<Imagen> imagenFirmada(
            @Header("Authorization") String token, @Path("id") long id, @Path("imagen") long imagen);
    @Multipart @POST("api/v1/productos/{id}/imagenes") Call<JsonObject> cargarImagen(
            @Header("Authorization") String token, @Path("id") long id, @Part("idCarga") RequestBody uuid, @Part MultipartBody.Part archivo);
    @DELETE("api/v1/productos/{id}/imagenes/{imagen}") Call<JsonObject> retirarImagen(
            @Header("Authorization") String token, @Path("id") long id, @Path("imagen") long imagen);
    @POST("api/v1/categorias") Call<Categoria> crearCategoria(@Header("Authorization") String token, @Body Categoria categoria);
    @POST("api/v1/productos") Call<Producto> crearProducto(@Header("Authorization") String token, @Body AltaProducto producto);
    @POST("api/v1/movimientos") Call<Confirmacion> registrar(@Header("Authorization") String token, @Body Movimiento movimiento);
    @GET("api/v1/movimientos/operaciones/{uuid}") Call<Confirmacion> confirmar(@Header("Authorization") String token, @Path("uuid") String uuid);
    @GET("api/v1/productos/{id}/movimientos") Call<Historial> historial(@Header("Authorization") String token,
            @Path("id") long id, @Query("antesDe") Long antesDe);
    @GET("api/v1/usuarios") Call<List<Trabajador>> trabajadores(@Header("Authorization") String token);
    @POST("api/v1/usuarios/{id}/estado") Call<JsonObject> gestionar(@Header("Authorization") String token,
            @Path("id") int id, @Body CambioTrabajador cambio);
}
