package com.example.gestion_comercial_njh;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

final class ValidacionCampos {
    private static final String LETRAS = "A-Za-zÁÉÍÓÚáéíóúÜüÑñ";

    private ValidacionCampos() {}

    static String normalizar(String valor) {
        return Normalizer.normalize(valor.replaceAll("\\A +| +\\z", ""), Normalizer.Form.NFC);
    }

    static boolean texto(String valor, int maximo) {
        return valor.matches("(?=.*[^ ])[\\x20-\\x7EÁÉÍÓÚáéíóúÜüÑñ’]{1," + maximo + "}");
    }

    static boolean direccion(String valor) {
        return valor.isEmpty() || valor.matches("(?=.{1,300}\\z)(?=.*[" + LETRAS + "0-9])[" + LETRAS + "0-9 .-]+");
    }

    static boolean sku(String valor) { return valor.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,149}"); }

    static boolean decimal(String valor, int enteros, int escala) {
        return valor.matches("(?:0|[1-9][0-9]{0," + (enteros - 1) + "})(?:\\.[0-9]{1," + escala + "})?");
    }

    static boolean precioReferencial(String valor) { return decimal(valor.replace(',', '.'), 4, 2); }

    static BigDecimal coordenada(String valor, int maximo) {
        if (!valor.matches("-?(?:0|[1-9][0-9]{0,2})(?:\\.[0-9]{1,6})?")) return null;
        var numero = new BigDecimal(valor);
        return numero.abs().compareTo(BigDecimal.valueOf(maximo)) <= 0 ? numero : null;
    }

    static boolean atributo(String valor, String tipo) {
        if (!texto(valor, 500)) return false;
        try {
            switch (tipo) {
                case "ENTERO": Integer.parseInt(valor); return valor.matches("-?[0-9]+");
                case "DECIMAL": new BigDecimal(valor); return valor.matches("-?[0-9]+(?:\\.[0-9]+)?");
                case "BOOLEANO": return "true".equals(valor) || "false".equals(valor);
                case "FECHA": LocalDate.parse(valor); return valor.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") && !valor.startsWith("0000");
                case "CADENA": return true;
                default: return false;
            }
        } catch (NumberFormatException | DateTimeParseException e) {
            return false;
        }
    }
}
