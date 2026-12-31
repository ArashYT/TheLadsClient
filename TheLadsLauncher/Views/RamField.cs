using System;
using System.Globalization;
using System.Linq;
using TheLadsLauncher.Controls;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;

namespace TheLadsLauncher.Views;

/// <summary>RAM picker: a number (typed, scrolled, arrow keys, or picked from the dropdown) and, past a divider,
/// a GB/MB switch. The unit only changes through that switch, never by typing. The value is kept in MB, 1-32 GB.</summary>
public sealed class RamField : Border
{
    private const int MinMb = 1024, MaxMb = 32 * 1024;
    private readonly TextBox _number = new()
    {
        Name = "Number", Width = 62, MinWidth = 0, MinHeight = 0, Padding = new Thickness(8, 0, 2, 0),
        BorderThickness = new Thickness(0), Background = Brushes.Transparent,
        TextAlignment = TextAlignment.Right, VerticalContentAlignment = VerticalAlignment.Center,
    };
    private readonly Button _unit = new()
    {
        Name = "Unit", Width = 42, Padding = new Thickness(0), Background = Brushes.Transparent, FontWeight = FontWeight.SemiBold, FontSize = 12,
        VerticalAlignment = VerticalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Center, VerticalContentAlignment = VerticalAlignment.Center,
    };
    private readonly Flyout _flyout = new() { Placement = PlacementMode.BottomEdgeAlignedRight };
    private bool _mbUnit;
    private int _mb = 8192;

    /// <summary>The user changed the value (not raised when code sets <see cref="Mb"/>).</summary>
    public event Action? Committed;

    public int Mb
    {
        get => _mb;
        set
        {
            int mb = Math.Clamp(value, MinMb, MaxMb);
            if (mb == _mb) return; // a refresh must not wipe what is being typed
            _mb = mb;
            Show();
        }
    }

    public RamField()
    {
        Height = 36;
        CornerRadius = new CornerRadius(6);
        BorderThickness = new Thickness(1);
        BorderBrush = Brush.Parse("#2C2D33");
        Background = Brush.Parse("#141519");
        ClipToBounds = true;
        foreach (var state in new[] { "PointerOver", "Focused" })
            _number.Resources["TextControlBackground" + state] = Brushes.Transparent;
        _number.Resources["TextControlBorderThemeThicknessFocused"] = new Thickness(0);

        var arrow = new Button
        {
            Name = "Dropdown", Width = 26, Padding = new Thickness(0), Background = Brushes.Transparent, Flyout = _flyout,
            VerticalAlignment = VerticalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Center, VerticalContentAlignment = VerticalAlignment.Center,
            Content = new Glyph { Kind = "angle-small-down", Size = 14 },
        };
        ToolTip.SetTip(arrow, "Pick an amount");
        ToolTip.SetTip(_unit, "Switch between GB and MB");
        Child = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Children = { _number, arrow, new Border { Width = 1, Background = BorderBrush }, _unit },
        };

        _flyout.Opening += (_, _) => _flyout.Content = Choices();
        _unit.Click += (_, _) => { Commit(); _mbUnit = !_mbUnit; Show(); };
        _number.GotFocus += (_, _) => _number.SelectAll();
        _number.LostFocus += (_, _) => Commit();
        _number.AddHandler(TextInputEvent, (_, e) =>
        {
            if (e.Text?.Any(ch => !char.IsAsciiDigit(ch) && ch is not ('.' or ',')) == true) e.Handled = true;
        }, RoutingStrategies.Tunnel);
        _number.AddHandler(KeyDownEvent, (_, e) =>
        {
            if (e.Key == Key.Enter) Commit();
            else if (e.Key is Key.Up or Key.Down) Step(e.Key == Key.Up ? 1 : -1);
            else return;
            e.Handled = true;
        }, RoutingStrategies.Tunnel);
        PointerWheelChanged += (_, e) =>
        {
            if (!_number.IsFocused || e.Delta.Y == 0) return; // unfocused, the wheel scrolls the page
            Step(Math.Sign(e.Delta.Y));
            e.Handled = true;
        };
        Show();
    }

    /// <summary>Takes over what is in the box; anything unreadable snaps back to the current value.</summary>
    public void Commit()
    {
        string text = (_number.Text ?? "").Trim().Replace(',', '.');
        if (text != Format(_mb) && double.TryParse(text, NumberStyles.AllowDecimalPoint, CultureInfo.InvariantCulture, out double v))
            Pick((int)Math.Clamp(Math.Round(_mbUnit ? v : v * 1024), MinMb, MaxMb));
        Show();
    }

    private void Step(int direction)
    {
        Commit();
        Pick(_mb + direction * (_mbUnit ? 256 : 512));
    }

    private void Pick(int mb)
    {
        int before = _mb;
        Mb = mb;
        if (_mb != before) Committed?.Invoke();
    }

    private string Format(int mb) => _mbUnit ? mb.ToString(CultureInfo.InvariantCulture) : (mb / 1024.0).ToString("0.##", CultureInfo.InvariantCulture);

    private void Show()
    {
        _number.Text = Format(_mb);
        _unit.Content = _mbUnit ? "MB" : "GB";
    }

    private Control Choices()
    {
        var list = new StackPanel { MinWidth = 96 };
        foreach (int gb in new[] { 2, 4, 6, 8, 10, 12, 16, 24, 32 })
        {
            var item = new Button
            {
                Content = $"{Format(gb * 1024)} {(_mbUnit ? "MB" : "GB")}", Background = Brushes.Transparent,
                HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Center,
                FontWeight = gb * 1024 == _mb ? FontWeight.Bold : FontWeight.Normal,
            };
            item.Click += (_, _) => { Pick(gb * 1024); Show(); _flyout.Hide(); };
            list.Children.Add(item);
        }
        return list;
    }
}
