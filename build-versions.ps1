# Build one jar per Minecraft version and collect them under .\versions\.
# Each target overrides minecraft_version / fabric_api_version / minecraft_dep / version.
# ASCII-only on purpose: PowerShell 5.1 reads BOM-less .ps1 as ANSI/GBK.
#
# Usage:
#   .\build-versions.ps1                       # build every target
#   .\build-versions.ps1 -Only 26.3            # build a single target
#   .\build-versions.ps1 -CompileOnly          # only compile (no jar), for fast probing
param(
	[string[]]$Only,
	[switch]$CompileOnly
)

# "Continue" on purpose: Gradle writes progress/warnings to stderr, and under
# "Stop" any stderr byte from a native command raises a terminating error.
# Failures are detected via $LASTEXITCODE instead.
$ErrorActionPreference = "Continue"
$env:JAVA_HOME = "D:\Java\jdk-25.0.5.1+2"
# derive from the script location: a hard-coded non-ASCII path would be mangled
# because PS 5.1 reads BOM-less .ps1 files as ANSI/GBK.
$root = $PSScriptRoot
$outDir = Join-Path $root "versions"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

# mc = build target version; api = Fabric API for that line;
# dep = minecraft dependency range written into fabric.mod.json; mod = jar version;
# cs   = compat set under src/compat/ (modern = 26.4+, legacy = <=26.3)
# cf   = comma separated flag dirs under src/compat/flags/ (stacked)
# rk   = recipe_unlocked condition field name: "recipes" (26.3+) / "recipe" (<=26.2)
$targets = @(
	@{ mc = "26.4";   api = "0.169.4+26.4";   dep = "~26.4";        mod = "1.1+26.4"; cs = "modern"; cf = "prediction,keyboard,coppercollection";        rk = "recipes" },
	@{ mc = "26.3";   api = "0.169.4+26.3";   dep = "~26.3";        mod = "1.1+26.3"; cs = "legacy"; cf = "prediction,keyboard,coppercollection";        rk = "recipes" },
	@{ mc = "26.2";   api = "0.161.2+26.2";   dep = "~26.2";        mod = "1.1+26.2"; cs = "legacy"; cf = "noprediction,keysym,coppercollection";        rk = "recipe" },
	@{ mc = "26.1.2"; api = "0.155.5+26.1.2"; dep = ">=26.1 <26.2"; mod = "1.1+26.1"; cs = "legacy2"; cf = "noprediction,keysym,copperfields";             rk = "recipe" }
)

$results = @()

foreach ($t in $targets) {
	if ($Only -and ($Only -notcontains $t.mc)) { continue }

	Write-Host ""
	Write-Host "==================== target $($t.mc)  (Fabric API $($t.api)) ===================="

	$task = if ($CompileOnly) { @("compileJava", "compileClientJava") } else { @("build") }
	# @($task): an if-branch yielding a one-element array is unrolled to a scalar,
	# and splatting a string passes it character by character. Force an array.
	[string[]]$gradleArgs = @($task) + @(
		"-Pminecraft_version=$($t.mc)",
		"-Pfabric_api_version=$($t.api)",
		"-Pminecraft_dep=$($t.dep)",
		"-Pcompat_set=$($t.cs)",
		"-Pcompat_flags=$($t.cf)",
		"-Precipe_key=$($t.rk)",
		"-Pversion=$($t.mod)",
		"--console=plain"
	)

	Push-Location $root
	try {
		$gradlew = Join-Path $root "gradlew.bat"
		& $gradlew @gradleArgs 2>&1 | Tee-Object -FilePath (Join-Path $root "build\build-$($t.mc.Replace('.','_')).log") | Select-Object -Last 5
		$code = $LASTEXITCODE
	} finally {
		Pop-Location
	}

	if ($code -ne 0) {
		Write-Host ">>> [$($t.mc)] FAILED (exit $code) - see build\build-$($t.mc.Replace('.','_')).log"
		$results += [pscustomobject]@{ mc = $t.mc; ok = $false; jar = "" }
		continue
	}

	if (-not $CompileOnly) {
		$src = Join-Path $root "build\libs\maze4d-$($t.mod).jar"
		if (Test-Path $src) {
			$dst = Join-Path $outDir "maze4d-$($t.mod).jar"
			Copy-Item $src $dst -Force
			$size = (Get-Item $dst).Length
			Write-Host (">>> [$($t.mc)] OK -> versions\maze4d-$($t.mod).jar ({0:N0} KB)" -f ($size / 1KB))
			$results += [pscustomobject]@{ mc = $t.mc; ok = $true; jar = $dst }
		} else {
			Write-Host ">>> [$($t.mc)] build succeeded but jar not found: $src"
			$results += [pscustomobject]@{ mc = $t.mc; ok = $false; jar = "" }
		}
	} else {
		Write-Host ">>> [$($t.mc)] COMPILE OK"
		$results += [pscustomobject]@{ mc = $t.mc; ok = $true; jar = "" }
	}
}

Write-Host ""
Write-Host "==================== summary ===================="
$results | Format-Table -AutoSize
