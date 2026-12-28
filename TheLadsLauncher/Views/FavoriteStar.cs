using System;
using Avalonia;
using Avalonia.Automation;
using Avalonia.Controls;
using Avalonia.Controls.Shapes;
using Avalonia.Layout;
using Avalonia.Media;
using TheLadsLauncher.Services;

namespace TheLadsLauncher.Views;

/// <summary>The favorite button of a mod or pack row: a filled gold star (as on Gallery tiles) or an outline.</summary>
internal static class FavoriteStar
{
    public static Button Create(FavoriteItem item)
    {
        var store = ContentFavorites.Shared;
        var button = new Button
        {
            Width = 30, Height = 30, Padding = new Thickness(0), VerticalAlignment = VerticalAlignment.Center,
            HorizontalContentAlignment = HorizontalAlignment.Center, VerticalContentAlignment = VerticalAlignment.Center
        };
        button.Classes.Add("icon");
        var star = new Path { Width = 15, Height = 15, Stretch = Stretch.Uniform, StrokeThickness = 1.4, StrokeJoin = PenLineJoin.Round };
        if (Application.Current!.TryGetResource("Ico.star", null, out var geometry)) star.Data = geometry as Geometry;
        button.Content = star;

        void Show()
        {
            bool on = store.IsFavorite(item);
            var brush = new SolidColorBrush(Color.Parse(on ? "#F2C94C" : "#9CA0AB"));
            star.Fill = on ? brush : Brushes.Transparent;
            star.Stroke = brush;
            string tip = on ? "Remove from favorites" : "Add to favorites";
            ToolTip.SetTip(button, tip);
            AutomationProperties.SetName(button, tip);
        }

        Show();
        button.AttachedToVisualTree += (_, _) => { store.Changed += Show; Show(); };
        button.DetachedFromVisualTree += (_, _) => store.Changed -= Show;
        button.Click += (_, e) => { e.Handled = true; store.Toggle(item); Show(); Controls.Motion.Pop(star); };
        return button;
    }
}
