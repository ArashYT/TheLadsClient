using System;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public class AutoRelaunchPolicyTests
{
    [Theory]
    [InlineData(false, true, true, true)]   // defaults: Sunflower MC relaunches
    [InlineData(false, true, false, false)] // defaults: everything else does not
    [InlineData(false, false, true, false)] // Sunflower toggle off
    [InlineData(true, false, false, true)]  // global on
    [InlineData(true, false, true, true)]
    public void IsEnabledFor_CombinesGlobalAndSunflowerSettings(bool global, bool sunflowerSetting, bool isSunflower, bool expected)
    {
        var settings = new LauncherSettings { AutoRelaunchOnCrash = global, SunflowerAutoRelaunchOnCrash = sunflowerSetting };
        Assert.Equal(expected, AutoRelaunchPolicy.IsEnabledFor(settings, isSunflower));
    }

    [Fact]
    public void SunflowerAutoRelaunch_IsOnByDefaultAndForOlderSettings()
    {
        Assert.True(new LauncherSettings().SunflowerAutoRelaunchOnCrash);
        Assert.False(new LauncherSettings().AutoRelaunchOnCrash);
        using var dir = new TestDirectory();
        string path = System.IO.Path.Combine(dir.Path, "settings.json");
        // An older file: no Sunflower key, and keys of a setting that no longer exists.
        System.IO.File.WriteAllText(path, "{\"AutoRelaunchOnCrash\":false,\"SomeRemovedSetting\":true,\"LastServerPort\":1234}");
        var loaded = LauncherSettings.LoadFrom(path);
        Assert.True(loaded.SunflowerAutoRelaunchOnCrash);
        Assert.Equal(1234, loaded.LastServerPort);
    }

    [Fact]
    public void ShouldRelaunch_RefusesWhenCancelled()
    {
        var policy = new AutoRelaunchPolicy();
        bool allowed = policy.ShouldRelaunch(TimeSpan.FromSeconds(60), wasCancelled: true, DateTimeOffset.UtcNow, out var reason);

        Assert.False(allowed);
        Assert.Contains("cancelled", reason, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public void ShouldRelaunch_RefusesWhenUptimeTooShort()
    {
        var policy = new AutoRelaunchPolicy();
        bool allowed = policy.ShouldRelaunch(TimeSpan.FromSeconds(5), wasCancelled: false, DateTimeOffset.UtcNow, out var reason);

        Assert.False(allowed);
        Assert.Contains("too quickly", reason, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public void ShouldRelaunch_AllowsUpToLimitThenPauses()
    {
        var policy = new AutoRelaunchPolicy();
        var now = DateTimeOffset.UtcNow;

        // Attempt 1: allowed
        bool attempt1 = policy.ShouldRelaunch(TimeSpan.FromSeconds(30), wasCancelled: false, now, out var reason1);
        Assert.True(attempt1);
        Assert.Contains("attempt 1", reason1, StringComparison.OrdinalIgnoreCase);

        // Attempt 2: allowed
        bool attempt2 = policy.ShouldRelaunch(TimeSpan.FromSeconds(45), wasCancelled: false, now.AddMinutes(1), out var reason2);
        Assert.True(attempt2);
        Assert.Contains("attempt 2", reason2, StringComparison.OrdinalIgnoreCase);

        // Attempt 3: paused (within 10 min)
        bool attempt3 = policy.ShouldRelaunch(TimeSpan.FromSeconds(45), wasCancelled: false, now.AddMinutes(2), out var reason3);
        Assert.False(attempt3);
        Assert.Contains("reached limit", reason3, StringComparison.OrdinalIgnoreCase);

        // After window expires (11 minutes later), allowed again
        bool attempt4 = policy.ShouldRelaunch(TimeSpan.FromSeconds(45), wasCancelled: false, now.AddMinutes(12), out var reason4);
        Assert.True(attempt4);
    }

    [Fact]
    public void ShouldSendCrashReport_RateLimitsReportsWithinWindow()
    {
        var policy = new AutoRelaunchPolicy();
        var now = DateTimeOffset.UtcNow;

        // First report: allowed
        Assert.True(policy.ShouldSendCrashReport(now));

        // Rapid crash within window: suppressed
        Assert.False(policy.ShouldSendCrashReport(now.AddSeconds(30)));
        Assert.False(policy.ShouldSendCrashReport(now.AddMinutes(5)));

        // After 10 min: allowed
        Assert.True(policy.ShouldSendCrashReport(now.AddMinutes(11)));
    }

    [Fact]
    public void CalculateUptime_WithLocalProcessStartTime_CalculatesAccurateUptime()
    {
        var now = DateTime.Now;
        var localStart = now.AddSeconds(-25);
        var uptime = AutoRelaunchPolicy.CalculateUptime(localStart, now);
        Assert.Equal(TimeSpan.FromSeconds(25), uptime);
    }

    [Fact]
    public void CalculateUptime_WhenStartTimeLocalAndNowUtc_DoesNotSkewByUtcOffset()
    {
        var localStart = DateTime.Now.AddSeconds(-30);
        var utcNow = DateTime.UtcNow;
        var uptime = AutoRelaunchPolicy.CalculateUptime(localStart, utcNow);
        Assert.True(uptime >= TimeSpan.FromSeconds(29) && uptime <= TimeSpan.FromSeconds(31));
    }

    [Fact]
    public void CalculateUptime_WhenStartTimeNull_ReturnsZero()
    {
        var uptime = AutoRelaunchPolicy.CalculateUptime(null, DateTime.Now);
        Assert.Equal(TimeSpan.Zero, uptime);
    }
}
