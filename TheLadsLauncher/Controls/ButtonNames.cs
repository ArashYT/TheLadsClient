using System.Linq;
using Avalonia.Automation;
using Avalonia.Controls;
using Avalonia.Interactivity;
using Avalonia.LogicalTree;

namespace TheLadsLauncher.Controls;

/// <summary>
/// Buttons whose Content is an icon or a panel have no text, so UI Automation (screen readers, QA scripts) named them after the
/// control type ("Avalonia.Controls.StackPanel"). Any Button without a name gets the first text it shows, or else its tooltip.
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
        // Ico buttons carry empty text Content, so only real text counts as already named.
        if (button.Content is string text && !string.IsNullOrWhiteSpace(text) || !string.IsNullOrEmpty(AutomationProperties.GetName(button))) return;
        // Visible text first ("Play"), the tooltip for icon-only buttons.
        string? name = button.GetLogicalDescendants().OfType<TextBlock>().Select(t => t.Text).FirstOrDefault(t => !string.IsNullOrWhiteSpace(t));
        if (string.IsNullOrWhiteSpace(name))
            name = ToolTip.GetTip(button) as string;
        if (!string.IsNullOrWhiteSpace(name)) AutomationProperties.SetName(button, name);
    }
}
