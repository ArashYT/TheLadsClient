using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;
using CmlLib.Core.ProcessBuilder;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public class StartupBoostTests
{
    private static string ShippedJar()
    {
        for (var d = new DirectoryInfo(AppContext.BaseDirectory); d != null; d = d.Parent)
        {
            var p = Path.Combine(d.FullName, "TheLadsLauncher", "boost", "lads-boost.jar");
            if (File.Exists(p)) return p;
        }
        throw new FileNotFoundException("TheLadsLauncher/boost/lads-boost.jar");
    }

    private static void WriteValidLbc4Cache(string dir, string dataFile = "cache-1000.dat", int dataSize = 128, bool writeOrder = true)
    {
        Directory.CreateDirectory(dir);
        File.WriteAllBytes(Path.Combine(dir, dataFile), new byte[dataSize]);
        using var ms = new MemoryStream();
        Span<byte> buf4 = stackalloc byte[4];
        Span<byte> buf8 = stackalloc byte[8];
        Span<byte> buf2 = stackalloc byte[2];
        BinaryPrimitives.WriteInt32BigEndian(buf4, StartupBoost.CacheMagic);
        ms.Write(buf4);
        ms.Write(new byte[32]); // envKey
        ms.WriteByte(1);        // perJarFlag = 1
        ms.Write(new byte[32]); // legacyKey
        byte[] nameBytes = Encoding.UTF8.GetBytes(dataFile);
        BinaryPrimitives.WriteUInt16BigEndian(buf2, (ushort)nameBytes.Length);
        ms.Write(buf2);
        ms.Write(nameBytes);
        BinaryPrimitives.WriteInt64BigEndian(buf8, dataSize);
        ms.Write(buf8);
        BinaryPrimitives.WriteInt32BigEndian(buf4, 0); // jarCount = 0
        ms.Write(buf4);
        BinaryPrimitives.WriteInt32BigEndian(buf4, 0); // entryCount = 0
        ms.Write(buf4);
        File.WriteAllBytes(Path.Combine(dir, "cache.idx"), ms.ToArray());
        if (writeOrder)
            File.WriteAllText(Path.Combine(dir, "order.txt"), "KEY 0000\n#TRIGGER\n");
    }

    [Fact]
    public void ShippedJar_MatchesPinnedHash()
    {
        using var s = File.OpenRead(ShippedJar());
        Assert.Equal(StartupBoost.JarSha256, Convert.ToHexString(SHA256.HashData(s)), ignoreCase: true);
    }

    [Theory]
    [InlineData("26.4", true)]
    [InlineData("26.3", true)]
    [InlineData("1.20.1", true)]
    [InlineData("1.8.9", true)]
    [InlineData("1.21.11", true)]
    [InlineData("1.21.1", true)]
    [InlineData("1.21.10", false)]
    [InlineData(null, false)]
    public void Arguments_OnlyForSupportedVersions(string? version, bool expected)
    {
        var args = StartupBoost.Arguments(new LauncherSettings(), @"C:\game", version, ShippedJar(), out _);
        Assert.Equal(expected, args.Length == 3);
        if (expected)
        {
            Assert.Equal("-javaagent:" + ShippedJar(), args[0]);
            Assert.Equal(@"-Dlads.boost.dir=C:\game\.lads-boost", args[1]);
            Assert.Equal(@"-Dlads.boost.gameDir=C:\game", args[2]);
        }
    }

    [Fact]
    public void Arguments_NoneWhenOffInSettings()
    {
        var args = StartupBoost.Arguments(new LauncherSettings { StartupBoost = false }, @"C:\game", "26.3", ShippedJar(), out var why);
        Assert.Empty(args);
        Assert.Equal("off in settings", why);
    }

    [Fact]
    public void Arguments_NoneWhenEnvOff()
    {
        string? old = Environment.GetEnvironmentVariable("LADS_BOOST");
        try
        {
            Environment.SetEnvironmentVariable("LADS_BOOST", "0");
            var args = StartupBoost.Arguments(new LauncherSettings { StartupBoost = true }, @"C:\game", "26.3", ShippedJar(), out var why);
            Assert.Empty(args);
            Assert.Equal("off in settings", why);
            Environment.SetEnvironmentVariable("LADS_BOOST", "1");
            Assert.NotEmpty(StartupBoost.Arguments(new LauncherSettings { StartupBoost = true }, @"C:\game", "26.3", ShippedJar(), out _));
        }
        finally { Environment.SetEnvironmentVariable("LADS_BOOST", old); }
    }

    [Fact]
    public void Arguments_PerJarKillSwitch_EmitsFlagAndSuppressesSeedDir()
    {
        var temp = Path.Combine(Path.GetTempPath(), "lads-boost-pj-" + Guid.NewGuid().ToString("N"));
        var seed = Path.Combine(temp, "seed");
        WriteValidLbc4Cache(seed);
        string? oldPerJar = Environment.GetEnvironmentVariable("LADS_BOOST_PER_JAR");
        string? oldSeed = Environment.GetEnvironmentVariable("LADS_BOOST_SEED");
        try
        {
            Environment.SetEnvironmentVariable("LADS_BOOST_PER_JAR", null);
            Environment.SetEnvironmentVariable("LADS_BOOST_SEED", null);
            var withSeed = StartupBoost.Arguments(new LauncherSettings(), @"C:\game", "26.4", ShippedJar(), seed, out _);
            Assert.Contains("-Dlads.boost.seedDir=" + seed, withSeed);
            Assert.DoesNotContain("-Dlads.boost.perJar=false", withSeed);

            Environment.SetEnvironmentVariable("LADS_BOOST_SEED", "0");
            var noSeed = StartupBoost.Arguments(new LauncherSettings(), @"C:\game", "26.4", ShippedJar(), seed, out _);
            Assert.DoesNotContain(noSeed, a => a.StartsWith("-Dlads.boost.seedDir=", StringComparison.Ordinal));
            Assert.DoesNotContain("-Dlads.boost.perJar=false", noSeed);

            Environment.SetEnvironmentVariable("LADS_BOOST_SEED", null);
            Environment.SetEnvironmentVariable("LADS_BOOST_PER_JAR", "0");
            var legacy = StartupBoost.Arguments(new LauncherSettings(), @"C:\game", "26.4", ShippedJar(), seed, out _);
            Assert.Contains("-Dlads.boost.perJar=false", legacy);
            Assert.DoesNotContain(legacy, a => a.StartsWith("-Dlads.boost.seedDir=", StringComparison.Ordinal));
        }
        finally
        {
            Environment.SetEnvironmentVariable("LADS_BOOST_PER_JAR", oldPerJar);
            Environment.SetEnvironmentVariable("LADS_BOOST_SEED", oldSeed);
            if (Directory.Exists(temp)) Directory.Delete(temp, true);
        }
    }

    [Fact]
    public void SeedCache_CopiesBundledOrSharedSeed_AndRespectsExistingOrCorruptCache()
    {
        var root = Path.Combine(Path.GetTempPath(), "lads-boost-seed-" + Guid.NewGuid().ToString("N"));
        try
        {
            var bundleRoot = Path.Combine(root, "bundle");
            var baseDir = Path.Combine(root, "base");
            var gameDir = Path.Combine(root, "game");
            Directory.CreateDirectory(gameDir);

            // 1. Shared seed used when no bundled seed exists
            var sharedSeed = StartupBoost.SharedSeedDirectory(baseDir, "26.4")!;
            WriteValidLbc4Cache(sharedSeed, "cache-shared.dat", 256);
            Assert.True(StartupBoost.SeedCache(bundleRoot, baseDir, gameDir, "26.4", new LauncherSettings()));
            var targetBoost = Path.Combine(gameDir, ".lads-boost");
            Assert.True(StartupBoost.IsValidCacheDir(targetBoost, out var copiedFile, out var copiedLen));
            Assert.Equal("cache-shared.dat", copiedFile);
            Assert.Equal(256, copiedLen);
            Assert.True(File.Exists(Path.Combine(targetBoost, "order.txt")));
            Assert.False(File.Exists(Path.Combine(targetBoost, "pending")));

            // 2. Does not overwrite an already-valid local cache
            var bundledSeed = StartupBoost.BundledSeedDirectory(bundleRoot, "26.4")!;
            WriteValidLbc4Cache(bundledSeed, "cache-bundled.dat", 512);
            Assert.False(StartupBoost.SeedCache(bundleRoot, baseDir, gameDir, "26.4", new LauncherSettings()));
            Assert.True(StartupBoost.IsValidCacheDir(targetBoost, out copiedFile, out _));
            Assert.Equal("cache-shared.dat", copiedFile);

            // 3. Fresh profile prefers bundled seed over shared seed
            var gameDir2 = Path.Combine(root, "game2");
            Directory.CreateDirectory(gameDir2);
            Assert.True(StartupBoost.SeedCache(bundleRoot, baseDir, gameDir2, "26.4", new LauncherSettings()));
            Assert.True(StartupBoost.IsValidCacheDir(Path.Combine(gameDir2, ".lads-boost"), out copiedFile, out _));
            Assert.Equal("cache-bundled.dat", copiedFile);

            // 4. Rejects seed with pending crash guard or truncated data file
            var gameDir3 = Path.Combine(root, "game3");
            File.WriteAllText(Path.Combine(bundledSeed, "pending"), "");
            File.WriteAllBytes(Path.Combine(sharedSeed, "cache-shared.dat"), new byte[10]); // wrong length
            Assert.False(StartupBoost.IsValidCacheDir(bundledSeed, out _, out _));
            Assert.False(StartupBoost.IsValidCacheDir(sharedSeed, out _, out _));
            Assert.False(StartupBoost.SeedCache(bundleRoot, baseDir, gameDir3, "26.4", new LauncherSettings()));
        }
        finally
        {
            if (Directory.Exists(root)) Directory.Delete(root, true);
        }
    }

    [Fact]
    public void PromoteToSharedSeed_CopiesHealthyLocalCacheAndSweepsOldDataFiles()
    {
        var root = Path.Combine(Path.GetTempPath(), "lads-boost-promote-" + Guid.NewGuid().ToString("N"));
        try
        {
            var baseDir = Path.Combine(root, "base");
            var gameDir = Path.Combine(root, "game");
            var localBoost = Path.Combine(gameDir, ".lads-boost");
            WriteValidLbc4Cache(localBoost, "cache-2000.dat", 300);

            Assert.True(StartupBoost.PromoteToSharedSeed(baseDir, gameDir, "26.4", new LauncherSettings()));
            var shared = StartupBoost.SharedSeedDirectory(baseDir, "26.4")!;
            Assert.True(StartupBoost.IsValidCacheDir(shared, out var df, out var dl));
            Assert.Equal("cache-2000.dat", df);
            Assert.Equal(300, dl);

            // Pending local cache is never promoted
            File.WriteAllText(Path.Combine(localBoost, "pending"), "");
            Assert.False(StartupBoost.PromoteToSharedSeed(baseDir, gameDir, "26.4", new LauncherSettings()));
        }
        finally
        {
            if (Directory.Exists(root)) Directory.Delete(root, true);
        }
    }

    [Fact]
    public void Arguments_NoneWhenJarChanged()
    {
        var copy = Path.Combine(Path.GetTempPath(), "lads-boost-test-" + Guid.NewGuid().ToString("N") + ".jar");
        File.Copy(ShippedJar(), copy);
        try
        {
            File.AppendAllText(copy, "x");
            Assert.Empty(StartupBoost.Arguments(new LauncherSettings(), @"C:\game", "26.3", copy, out var why));
            Assert.Equal("agent jar does not match its known hash", why);
            Assert.Empty(StartupBoost.Arguments(new LauncherSettings(), @"C:\game", "26.3", copy + ".missing", out why));
            Assert.Equal("agent jar missing", why);
        }
        finally { File.Delete(copy); }
    }

    /// <summary>The user's own agent is still refused; ours is only appended after that check.</summary>
    [Fact]
    public void UserAgent_StillBlocked_OursAddedAfterValidation()
    {
        var bad = new MLaunchOption { ExtraJvmArguments = new[] { MArgument.FromCommandLine("-javaagent:evil.jar") } };
        Assert.Throws<InvalidOperationException>(() => LaunchService.EnsureSecurityJvmArguments(bad));

        var ok = new MLaunchOption();
        LaunchService.EnsureSecurityJvmArguments(ok);
        var game = Path.GetTempPath();
        StartupBoost.Apply(ok, new LauncherSettings(), game, "26.3");
        var values = ok.ExtraJvmArguments!.SelectMany(a => a.Values).ToList();
        if (File.Exists(StartupBoost.JarPath))
            Assert.Contains("-javaagent:" + StartupBoost.JarPath, values);
        else
            Assert.DoesNotContain(values, v => v.StartsWith("-javaagent", StringComparison.OrdinalIgnoreCase));
    }

    [Theory]
    [InlineData(0, 512, 10240, 5120)]
    [InlineData(0, 512, 8192, 4096)]
    [InlineData(0, 512, 4096, 2048)]
    [InlineData(0, 512, 16384, 6144)]
    [InlineData(0, 512, 1536, 1536)]
    [InlineData(0, 8192, 10240, 8192)]
    [InlineData(768, 512, 3072, 768)]
    public void ModpackStartupHeap_ScalesLargePacksAndRespectsExplicitMin(int instanceMin, int settingsMin, int maxMb, int expected)
    {
        Assert.Equal(expected, ModpackLauncher.StartupHeapMb(instanceMin, settingsMin, maxMb));
    }

    [Fact]
    public void ModpackStartupBoost_OnlyOwnFabricSupportedVersions_AndCanonicalSeedKey()
    {
        var sunflower = new ModpackInstance { Id = "arash-ryleigh", Loader = "fabric", McVersion = "1.21.1" };
        var sunflowerDev = new ModpackInstance { Id = "arash-ryleigh-dev", Loader = "fabric", McVersion = "1.21.1" };
        var external = new ModpackInstance { Id = "ext", Loader = "fabric", McVersion = "1.21.1", ExternalGameDirectory = @"C:\ext" };
        var forge = new ModpackInstance { Id = "zero-smp", Loader = "forge", McVersion = "1.20.1" };

        Assert.True(ModpackLauncher.ShouldUseStartupBoost(sunflower));
        Assert.True(ModpackLauncher.ShouldUseStartupBoost(sunflowerDev));
        Assert.False(ModpackLauncher.ShouldUseStartupBoost(external));
        Assert.False(ModpackLauncher.ShouldUseStartupBoost(forge));
        Assert.Equal("modpack-arash-ryleigh-1.21.1", ModpackLauncher.StartupBoostSeedKey(sunflower));
        Assert.Equal(ModpackLauncher.StartupBoostSeedKey(sunflower), ModpackLauncher.StartupBoostSeedKey(sunflowerDev));
    }

    [Fact]
    public void SeedKey_IsolatesModpackSharedSeedFromPlainVersionSeed()
    {
        var root = Path.Combine(Path.GetTempPath(), "lads-boost-packseed-" + Guid.NewGuid().ToString("N"));
        try
        {
            var bundleRoot = Path.Combine(root, "bundle");
            var baseDir = Path.Combine(root, "base");
            var packGame = Path.Combine(root, "pack");
            var packGameFresh = Path.Combine(root, "pack-fresh");
            Directory.CreateDirectory(packGame);
            Directory.CreateDirectory(packGameFresh);

            // Plain 1.21.1 shared seed exists; fresh modpack falls back to it before pack-specific seed exists
            var plainShared = StartupBoost.SharedSeedDirectory(baseDir, "1.21.1")!;
            WriteValidLbc4Cache(plainShared, "cache-plain.dat", 128);
            const string packKey = "modpack-arash-ryleigh-1.21.1";

            Assert.Equal(plainShared, StartupBoost.ResolveSeedDirectory(bundleRoot, baseDir, "1.21.1", packKey));

            // Promote modpack local cache under isolated seedKey; plain 1.21.1 seed must stay untouched
            WriteValidLbc4Cache(Path.Combine(packGame, ".lads-boost"), "cache-pack.dat", 512);
            Assert.True(StartupBoost.PromoteToSharedSeed(baseDir, packGame, "1.21.1", new LauncherSettings(), seedKey: packKey));

            Assert.True(StartupBoost.IsValidCacheDir(plainShared, out var plainFile, out _));
            Assert.Equal("cache-plain.dat", plainFile);

            var packShared = StartupBoost.SharedSeedDirectory(baseDir, packKey)!;
            Assert.Equal(packShared, StartupBoost.ResolveSeedDirectory(bundleRoot, baseDir, "1.21.1", packKey));
            Assert.True(StartupBoost.SeedCache(bundleRoot, baseDir, packGameFresh, "1.21.1", new LauncherSettings(), seedKey: packKey));
            Assert.True(StartupBoost.IsValidCacheDir(Path.Combine(packGameFresh, ".lads-boost"), out var freshFile, out _));
            Assert.Equal("cache-pack.dat", freshFile);
        }
        finally
        {
            if (Directory.Exists(root)) Directory.Delete(root, true);
        }
    }
}
