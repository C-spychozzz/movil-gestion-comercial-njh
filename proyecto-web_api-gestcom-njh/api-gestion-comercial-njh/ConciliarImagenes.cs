using Inventario.Application;

namespace api_gestion_comercial_njh;

internal sealed class ConciliarImagenes(IServiceScopeFactory scopes, ILogger<ConciliarImagenes> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(10));
        while (await timer.WaitForNextTickAsync(stoppingToken))
        {
            try
            {
                await using var scope = scopes.CreateAsyncScope();
                await scope.ServiceProvider.GetRequiredService<IImagenes>().Conciliar(stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { break; }
            catch (Exception e) { logger.LogWarning("Conciliación de imágenes interrumpida: {Tipo}", e.GetType().Name); }
        }
    }
}
