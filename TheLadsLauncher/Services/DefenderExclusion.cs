using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Threading.Tasks;

namespace TheLadsLauncher.Services;

/// <summary>
/// Opt-in Windows Defender folder exclusions for heavy modpack instance directories.
/// Never runs automatically without player consent and never targets paths outside the launcher data directory.
/// </summary>
public static class DefenderExclusion
{
    private const int StatusTimeoutMs = 5000;

    // Full path: the elevated call must never pick up a powershell.exe from PATH or the working folder.
    private static string PowerShellPath =>
        Path.Combine(Environment.SystemDirectory, "WindowsPowerShell", "v1.0", "powershell.exe");

    /// <summary>
    /// Reads Defender real-time protection status via PowerShell WMI (<c>Get-MpComputerStatus</c>) without elevation.
    /// Returns <see langword="false"/> on non-Windows platforms, timeouts, or any error.
    /// </summary>
    public static bool IsRealtimeProtectionOn()
    {
        if (!OperatingSystem.IsWindows()) return false;
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = PowerShellPath,
                Arguments = "-NoProfile -Command \"(Get-MpComputerStatus).RealTimeProtectionEnabled\"",
                UseShellExecute = false,
                CreateNoWindow = true,
                WindowStyle = ProcessWindowStyle.Hidden,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            using var process = Process.Start(psi);
            if (process == null) return false;
            var outputTask = process.StandardOutput.ReadToEndAsync();
            var errorTask = process.StandardError.ReadToEndAsync();
            if (!process.WaitForExit(StatusTimeoutMs))
            {
                try { process.Kill(entireProcessTree: true); } catch { }
                return false;
            }
            if (process.ExitCode != 0) return false;
            if (!outputTask.Wait(1000)) return false;
            _ = errorTask.IsCompleted;
            return string.Equals(outputTask.Result.Trim(), "True", StringComparison.OrdinalIgnoreCase);
        }
        catch
        {
            return false;
        }
    }

    /// <summary>
    /// Builds the PowerShell command that adds <paramref name="path"/> to Windows Defender exclusions,
    /// doubling single quotes for safe single-quoted string embedding.
    /// </summary>
    public static string BuildCommand(string path)
    {
        ArgumentNullException.ThrowIfNull(path);
        return $"Add-MpPreference -ExclusionPath '{path.Replace("'", "''")}'";
    }

    /// <summary>
    /// Returns <see langword="true"/> only when <paramref name="path"/> is an existing directory
    /// strictly inside <paramref name="dataDirectory"/> (never a root or <paramref name="dataDirectory"/> itself).
    /// </summary>
    public static bool IsSafeTarget(string path, string dataDirectory)
    {
        if (string.IsNullOrWhiteSpace(path) || string.IsNullOrWhiteSpace(dataDirectory)) return false;
        if (!Path.IsPathFullyQualified(path) || !Path.IsPathFullyQualified(dataDirectory)) return false;

        try
        {
            string fullTarget = Path.TrimEndingDirectorySeparator(Path.GetFullPath(path));
            string fullData = Path.TrimEndingDirectorySeparator(Path.GetFullPath(dataDirectory));

            string? targetRoot = Path.GetPathRoot(fullTarget);
            if (string.IsNullOrEmpty(targetRoot)
                || string.Equals(fullTarget, targetRoot, StringComparison.OrdinalIgnoreCase)
                || string.Equals(fullTarget, Path.TrimEndingDirectorySeparator(targetRoot), StringComparison.OrdinalIgnoreCase)
                || Path.GetDirectoryName(fullTarget) == null)
            {
                return false;
            }

            if (string.Equals(fullTarget, fullData, StringComparison.OrdinalIgnoreCase))
                return false;

            string prefix = fullData.EndsWith(Path.DirectorySeparatorChar)
                ? fullData
                : fullData + Path.DirectorySeparatorChar;
            if (!fullTarget.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                return false;

            return Directory.Exists(fullTarget);
        }
        catch
        {
            return false;
        }
    }

    /// <summary>
    /// Prompts for elevation (UAC) to add <paramref name="path"/> to Windows Defender exclusions.
    /// Refuses unsafe targets, returns <see langword="false"/> on UAC cancel (Win32 1223) or any failure, and never throws.
    /// </summary>
    public static async Task<bool> AddAsync(string path, string dataDirectory)
    {
        if (!OperatingSystem.IsWindows()) return false;
        if (!IsSafeTarget(path, dataDirectory)) return false;

        try
        {
            string target = Path.TrimEndingDirectorySeparator(Path.GetFullPath(path));
            string command = BuildCommand(target);
            string encoded = Convert.ToBase64String(Encoding.Unicode.GetBytes(command));
            var psi = new ProcessStartInfo
            {
                FileName = PowerShellPath,
                Arguments = $"-NoProfile -NonInteractive -WindowStyle Hidden -EncodedCommand {encoded}",
                UseShellExecute = true,
                Verb = "runas",
                WindowStyle = ProcessWindowStyle.Hidden
            };

            using var process = Process.Start(psi);
            if (process == null) return false;
            await process.WaitForExitAsync().ConfigureAwait(false);
            return process.ExitCode == 0;
        }
        catch (Win32Exception)
        {
            return false;
        }
        catch
        {
            return false;
        }
    }
}
