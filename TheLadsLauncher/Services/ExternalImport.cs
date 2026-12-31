using System;
using System.IO;
using System.Linq;
using System.Threading;

namespace TheLadsLauncher.Services;

/// <summary>Copies another launcher's instance into a Lads modpack ("My Modpacks"). The original is only read.</summary>
public static class ExternalImport
{
    // At the top of the game folder: the other launcher's own record and what only says how past runs went.
    private static readonly string[] Skipped = { "minecraftinstance.json", "logs", "crash-reports" };

    /// <summary>A new modpack with <paramref name="source"/>'s game folder (mods, config, worlds, packs, options), version, loader and
    /// memory. instance.json is written last, so a copy that did not finish is never listed; one that fails or is cancelled is removed.</summary>
    public static ModpackInstance Import(string dataDirectory, ExternalInstance source, Action<string>? status, CancellationToken token, bool? ladsCore = null)
    {
        if (ExternalInstances.DirectLaunchProblem(source) is { } problem)
            throw new InvalidOperationException($"{source.Name} cannot be imported: {problem}.");
        if (!Directory.Exists(source.GameDirectory)) throw new DirectoryNotFoundException($"{source.GameDirectory} is gone.");
        if (SafeFileOps.IsSameOrInside(Modpacks.Root(dataDirectory), source.GameDirectory))
            throw new InvalidOperationException($"{source.Name}'s folder holds the Lads modpacks, so it cannot be copied into them.");

        var instance = Modpacks.NewInstance(dataDirectory, source.Name);
        try
        {
            instance.McVersion = source.McVersion!;
            instance.Loader = source.Loader!;
            instance.LoaderVersion = source.LoaderVersion ?? "";
            instance.MaxRamMb = source.MaxRamMb ?? 0;

            var files = new DirectoryInfo(source.GameDirectory)
                .EnumerateFiles("*", new EnumerationOptions { RecurseSubdirectories = true, AttributesToSkip = 0, IgnoreInaccessible = false })
                .Select(f => (File: f, Relative: Path.GetRelativePath(source.GameDirectory, f.FullName)))
                .Where(f => !Skipped.Contains(f.Relative.Split(Path.DirectorySeparatorChar)[0], StringComparer.OrdinalIgnoreCase))
                .ToList();
            int done = 0;
            long shown = 0;
            foreach (var (file, relative) in files)
            {
                token.ThrowIfCancellationRequested();
                var target = Path.Combine(instance.GameDirectory, relative);
                Directory.CreateDirectory(Path.GetDirectoryName(target)!);
                file.CopyTo(target);
                if (file.IsReadOnly) File.SetAttributes(target, FileAttributes.Normal);
                done++;
                long now = Environment.TickCount64;
                if (now - shown < 100 && done < files.Count) continue;
                shown = now;
                status?.Invoke($"Importing {source.Name}: {done}/{files.Count} files...");
            }

            if (source.IconFile is { } icon && File.Exists(icon))
            {
                File.Copy(icon, Path.Combine(instance.Directory, "icon.png"), overwrite: true);
                instance.IconPath = "icon.png";
            }
            instance.LadsCore = ladsCore;
            if (ladsCore == false) ModpackCoreSync.Sync(instance); // a copied Core is switched off right away
            Modpacks.Save(instance);
            return instance;
        }
        catch
        {
            SafeFileOps.DeleteTree(instance.Directory);
            throw;
        }
    }
}
