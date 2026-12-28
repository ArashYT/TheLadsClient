using System;
using System.Threading.Tasks;
using Avalonia.Interactivity;
using Avalonia.Media;
using Avalonia.Threading;
using TheLadsLauncher.Services;

namespace TheLadsLauncher;

/// <summary>The Play page's "Play The Lads Network" card: live status (a real status ping), one click launches and joins.</summary>
public partial class MainWindow
{
    private static readonly IBrush NetworkOnline = new SolidColorBrush(Color.Parse("#50C878"));
    private static readonly IBrush NetworkOffline = new SolidColorBrush(Color.Parse("#6B6D76"));

    private void StartNetworkStatus()
    {
        var timer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(30) };
        timer.Tick += async (_, _) =>
        {
            if (!OutOfSight && HomePage.IsVisible && !AnyGameRunning()) await RefreshNetworkStatusAsync(); // nothing while in the tray, on another page or in game
        };
        timer.Start();
        _ = RefreshNetworkStatusAsync();
    }

    private async Task RefreshNetworkStatusAsync()
    {
        var status = await ServerStatusService.SlpAsync(ServerListService.PinnedAddress);
        NetworkStatusDot.Fill = status != null ? NetworkOnline : NetworkOffline;
        NetworkStatusText.Text = status == null ? "Offline"
            : "Online · " + status.Players + (status.Players == 1 ? " player" : " players");
    }

    private async void NetworkPlay_Click(object? sender, RoutedEventArgs e) =>
        await StartLaunchAsync(false, new GraphicsRenderer.Relaunch("Network", null, ServerListService.PinnedAddress));
}
