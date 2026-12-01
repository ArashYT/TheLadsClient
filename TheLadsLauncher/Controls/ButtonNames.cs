using System.Linq;
using Avalonia.Automation;
using Avalonia.Controls;
using Avalonia.Interactivity;
using Avalonia.LogicalTree;

namespace TheLadsLauncher.Controls;

/// <summary>
/// Buttons whose Content is an icon or a panel have no text, so UI Automation (screen readers, QA scripts) named them after the
/// control type ("Avalonia.Controls.StackPanel"). Any Button without a name gets its tooltip, or else the first text it shows.
/// </summary>
public static class ButtonNames
{
    private static bool _installed;

    public static void Install()
    {
        if (_installed) return;
        _installed = true;
        Control.LoadedEvent.AddClassHandler<Button>((button, _) => Name(button), RoutingStrategies.Direct);
    }

    private static void Name(Button button)
    {
        if (button.Content is string || !string.IsNullOrEmpty(AutomationProperties.GetName(button))) return;
        string? name = ToolTip.GetTip(button) as string;
        if (string.IsNullOrWhiteSpace(name))
            name = button.GetLogicalDescendants().OfType<TextBlock>().Select(t => t.Text).FirstOrDefault(t => !string.IsNullOrWhiteSpace(t));
        if (!string.IsNullOrWhiteSpace(name)) AutomationProperties.SetName(button, name);
    }
}
