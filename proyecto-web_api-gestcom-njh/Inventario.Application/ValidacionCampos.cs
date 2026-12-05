using System.Text;
using System.Text.RegularExpressions;

namespace Inventario.Application;

public static class ValidacionCampos
{
    public static string? Normalizar(string? valor)
    {
        if (valor?.Trim(' ') is not { Length: > 0 } texto) return null;
        try { return texto.Normalize(NormalizationForm.FormC); }
        catch (ArgumentException) { return texto; }
    }

    public static bool Texto(string? valor, int maximo) => Normalizar(valor) is { Length: > 0 } texto &&
        texto.Length <= maximo && Regex.IsMatch(texto, @"\A[\x20-\x7EÁÉÍÓÚáéíóúÜüÑñ’]+\z");

    public static bool Sku(string? valor) => Normalizar(valor) is { } texto &&
        Regex.IsMatch(texto, @"\A[A-Za-z0-9][A-Za-z0-9._-]{0,149}\z");

    public static bool Direccion(string? valor) => Normalizar(valor) is not { } texto ||
        Regex.IsMatch(texto, @"\A(?=.{1,300}\z)(?=.*[A-Za-zÁÉÍÓÚáéíóúÜüÑñ0-9])[A-Za-zÁÉÍÓÚáéíóúÜüÑñ0-9 .-]+\z");
}
