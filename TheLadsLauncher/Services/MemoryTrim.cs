using System;
using System.Diagnostics;
using System.Runtime;
using System.Runtime.InteropServices;
using System.Threading;

namespace TheLadsLauncher.Services;

/// <summary>Gives memory back to Windows once the launcher is out of the way (minimized, in the tray, a game running).</summary>
public static class MemoryTrim
{
    private static readonly Timer Debounce = new(_ => Run());
    private static long _lastRun = long.MinValue / 2;

    /// <summary>Trims in 3 s, and never within 60 s of the last trim.</summary>
    public static void Schedule()
        => Debounce.Change(Math.Max(3000, 60_000 - (Environment.TickCount64 - Interlocked.Read(ref _lastRun))), Timeout.Infinite);

    public static void Cancel() => Debounce.Change(Timeout.Infinite, Timeout.Infinite);

    private static void Run()
    {
        try
        {
            Interlocked.Exchange(ref _lastRun, Environment.TickCount64);
            GCSettings.LargeObjectHeapCompactionMode = GCLargeObjectHeapCompactionMode.CompactOnce;
            GC.Collect(2, GCCollectionMode.Aggressive, true, true);
            if (!OperatingSystem.IsWindows()) return;
            using var process = Process.GetCurrentProcess();
            SetProcessWorkingSetSizeEx(process.Handle, -1, -1, 0);
        }
        catch (Exception) { } // only an optimisation; a timer callback must not throw
    }

    [DllImport("kernel32.dll")]
    private static extern bool SetProcessWorkingSetSizeEx(IntPtr process, nint minimum, nint maximum, uint flags);
}
