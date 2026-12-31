using System;
using System.IO;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public class DefenderExclusionTests : IDisposable
{
    private readonly string _tempRoot;
    private readonly string _dataDir;
    private readonly string _outsideDir;

    public DefenderExclusionTests()
    {
        _tempRoot = Path.Combine(Path.GetTempPath(), "thelads_defender_test_" + Guid.NewGuid().ToString("N"));
        _dataDir = Path.Combine(_tempRoot, "data");
        _outsideDir = Path.Combine(_tempRoot, "outside");
        Directory.CreateDirectory(_dataDir);
        Directory.CreateDirectory(_outsideDir);
    }

    public void Dispose()
    {
        try { Directory.Delete(_tempRoot, true); } catch { }
    }

    [Fact]
    public void BuildCommand_FormatsSimplePath()
    {
        string cmd = DefenderExclusion.BuildCommand(@"C:\Users\Player\AppData\Roaming\.theladsclient\instances\sunflower\minecraft");
        Assert.Equal(@"Add-MpPreference -ExclusionPath 'C:\Users\Player\AppData\Roaming\.theladsclient\instances\sunflower\minecraft'", cmd);
    }

    [Fact]
    public void BuildCommand_DoublesSingleQuotes()
    {
        string cmd = DefenderExclusion.BuildCommand(@"C:\Users\O'Brien\My 'Mods'\pack");
        Assert.Equal(@"Add-MpPreference -ExclusionPath 'C:\Users\O''Brien\My ''Mods''\pack'", cmd);
    }

    [Fact]
    public void BuildCommand_ThrowsOnNull()
    {
        Assert.Throws<ArgumentNullException>(() => DefenderExclusion.BuildCommand(null!));
    }

    [Fact]
    public void IsSafeTarget_AcceptsExistingDirectoryInsideDataDir()
    {
        string target = Directory.CreateDirectory(Path.Combine(_dataDir, "instances", "sunflower", "minecraft")).FullName;
        Assert.True(DefenderExclusion.IsSafeTarget(target, _dataDir));
    }

    [Fact]
    public void IsSafeTarget_IsCaseInsensitiveAndAllowsTrailingSeparators()
    {
        string target = Directory.CreateDirectory(Path.Combine(_dataDir, "Instances", "ZeroSmp", "minecraft")).FullName;
        Assert.True(DefenderExclusion.IsSafeTarget(target.ToLowerInvariant() + Path.DirectorySeparatorChar, _dataDir.ToUpperInvariant() + Path.DirectorySeparatorChar));
    }

    [Fact]
    public void IsSafeTarget_RejectsDataDirectoryItself()
    {
        Assert.False(DefenderExclusion.IsSafeTarget(_dataDir, _dataDir));
        Assert.False(DefenderExclusion.IsSafeTarget(_dataDir + Path.DirectorySeparatorChar, _dataDir));
    }

    [Fact]
    public void IsSafeTarget_RejectsDriveRoot()
    {
        string root = Path.GetPathRoot(_dataDir)!;
        Assert.False(DefenderExclusion.IsSafeTarget(root, _dataDir));
        Assert.False(DefenderExclusion.IsSafeTarget(root, root));
    }

    [Fact]
    public void IsSafeTarget_RejectsMissingDirectoryAndFiles()
    {
        string missing = Path.Combine(_dataDir, "instances", "does-not-exist");
        Assert.False(DefenderExclusion.IsSafeTarget(missing, _dataDir));

        string file = Path.Combine(_dataDir, "not-a-dir.txt");
        File.WriteAllText(file, "x");
        Assert.False(DefenderExclusion.IsSafeTarget(file, _dataDir));
    }

    [Fact]
    public void IsSafeTarget_RejectsSiblingPrefixDirectory()
    {
        string sibling = Directory.CreateDirectory(_dataDir + "2").FullName;
        string insideSibling = Directory.CreateDirectory(Path.Combine(sibling, "pack")).FullName;
        Assert.False(DefenderExclusion.IsSafeTarget(insideSibling, _dataDir));
    }

    [Fact]
    public void IsSafeTarget_RejectsDotDotTraversalOutsideAndToDataRoot()
    {
        string sub = Directory.CreateDirectory(Path.Combine(_dataDir, "instances")).FullName;

        string escapeToOutside = Path.Combine(sub, "..", "..", "outside");
        Assert.False(DefenderExclusion.IsSafeTarget(escapeToOutside, _dataDir));

        string backToDataDir = Path.Combine(sub, "..");
        Assert.False(DefenderExclusion.IsSafeTarget(backToDataDir, _dataDir));

        string validNormalized = Path.Combine(sub, "..", "instances");
        Assert.True(DefenderExclusion.IsSafeTarget(validNormalized, _dataDir));
    }

    [Fact]
    public void IsSafeTarget_RejectsRelativeAndBlankPaths()
    {
        Assert.False(DefenderExclusion.IsSafeTarget("instances", _dataDir));
        Assert.False(DefenderExclusion.IsSafeTarget(".", _dataDir));
        Assert.False(DefenderExclusion.IsSafeTarget("", _dataDir));
        Assert.False(DefenderExclusion.IsSafeTarget("   ", _dataDir));
        Assert.False(DefenderExclusion.IsSafeTarget(_outsideDir, ""));
    }
}
