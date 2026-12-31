using System;
using System.IO;
using System.Linq;

namespace TheLadsLauncher.Services;

/// <summary>
/// Screenshots of the launcher's own modpack instances belong in the global .minecraft screenshots folder. Lads Core already
/// saves there; packs without it write into the instance, so those files are moved after the game and at launcher start.
/// Other launchers' instances are never touched.
/// </summary>
public static class InstanceScreenshots
{
    /// <summary>Moves what <paramref name="instance"/> has into <paramref name="globalDirectory"/>; returns how many moved.</summary>
    public static int Move(ModpackInstance instance, string globalDirectory)
    {
        if (instance.IsExternal) return 0;
        var source = Path.Combine(instance.GameDirectory, "screenshots");
        if (!Directory.Exists(source) || SafeFileOps.IsLink(source) || SafeFileOps.PathsEqual(source, globalDirectory)) return 0;
        int moved = 0;
        foreach (var file in Directory.GetFiles(source))
        {
            try
            {
                Directory.CreateDirectory(globalDirectory);
                var target = Path.Combine(globalDirectory, Path.GetFileName(file));
                for (int n = 2; File.Exists(target) && !SameContent(file, target); n++)
                    target = Path.Combine(globalDirectory, $"{Path.GetFileNameWithoutExtension(file)} ({n}){Path.GetExtension(file)}");
                if (File.Exists(target)) File.Delete(file); // an earlier version copied it there
                else File.Move(file, target);
                moved++;
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // in use: the next sweep takes it
        }
        return moved;
    }

    /// <summary>Every own instance; returns how many files moved.</summary>
    public static int MoveAll(string dataDirectory, string globalDirectory) =>
        Modpacks.List(dataDirectory).Sum(instance => Move(instance, globalDirectory));

    private static bool SameContent(string a, string b) =>
        new FileInfo(a).Length == new FileInfo(b).Length && File.ReadAllBytes(a).AsSpan().SequenceEqual(File.ReadAllBytes(b));
}
