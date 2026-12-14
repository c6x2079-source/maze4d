# Pre-fetch Minecraft client/server jars into the Loom cache, bypassing the
# piston-data download that stalls at 0 bytes.
# Usage: .\fetch-mc-jars.ps1 -Versions 26.3,26.2,26.1.2
# ASCII-only on purpose: PowerShell 5.1 reads BOM-less .ps1 as ANSI/GBK.
#
# Network to Mojang is flaky here, so:
#   metadata: BMCLAPI version json -> official manifest, cached under build\mcjson
#   jars:     BMCLAPI mirror -> launcher.mojang.com -> piston-data
# Every jar is verified against the sha1 in the metadata, so a mirror cannot
# corrupt the result.
param([string[]]$Versions = @("26.3"))

$ErrorActionPreference = "Continue"
$ProgressPreference = "SilentlyContinue"
$cacheRoot = "D:\GradleHome\caches\fabric-loom"
# derive from the script location: a hard-coded non-ASCII path would be mangled
# because PS 5.1 reads BOM-less .ps1 files as ANSI/GBK.
$jsonCache = Join-Path $PSScriptRoot "build\mcjson"
New-Item -ItemType Directory -Force -Path $jsonCache | Out-Null
$mirror = "https://bmclapi2.bangbang93.com/version"

function Get-JsonCached {
	param([string]$VersionId, [string]$CachePath, [string[]]$Urls)

	if (Test-Path $CachePath) {
		try { return (Get-Content $CachePath -Raw -Encoding UTF8 | ConvertFrom-Json) } catch { }
	}
	foreach ($u in $Urls) {
		for ($i = 1; $i -le 4; $i++) {
			try {
				$j = Invoke-RestMethod -Uri $u -TimeoutSec 60
				$j | ConvertTo-Json -Depth 40 | Out-File $CachePath -Encoding UTF8
				Write-Host "  [$VersionId] metadata from $u"
				return $j
			} catch {
				Write-Host "  [$VersionId] metadata try $i failed at $u : $($_.Exception.Message)"
				Start-Sleep -Seconds 3
			}
		}
	}
	return $null
}

function Save-RemoteFile {
	param([string[]]$Urls, [string]$Dest, [long]$ExpectedSize, [string]$ExpectedSha1)

	foreach ($url in $Urls) {
		Write-Host "    source: $url"
		for ($round = 1; $round -le 6; $round++) {
			if (Test-Path $Dest) {
				$len = (Get-Item $Dest).Length
				if ($len -eq $ExpectedSize) { break }
				if ($len -gt $ExpectedSize) { Remove-Item $Dest -Force -ErrorAction SilentlyContinue }
			}
			# --speed-limit/--speed-time: abort a stalled transfer quickly instead of
			# waiting out --max-time (BMCLAPI has no /server and just hangs there).
			& curl.exe -sS -L --fail -C - --retry 2 --retry-delay 2 --connect-timeout 20 `
				--speed-limit 10240 --speed-time 20 --max-time 600 -o $Dest $url 2>$null
			if (Test-Path $Dest) {
				$now = (Get-Item $Dest).Length
				Write-Host ("      round {0}: {1:N1} / {2:N1} MB" -f $round, ($now / 1MB), ($ExpectedSize / 1MB))
				if ($now -eq $ExpectedSize) { break }
			}
			Start-Sleep -Seconds 2
		}
		if ((Test-Path $Dest) -and (Get-Item $Dest).Length -eq $ExpectedSize) {
			$sha1 = (Get-FileHash -Algorithm SHA1 $Dest).Hash.ToLower()
			if ($sha1 -eq $ExpectedSha1) { return $true }
			Write-Host "      sha1 mismatch expected=$ExpectedSha1 actual=$sha1"
			Remove-Item $Dest -Force -ErrorAction SilentlyContinue
		}
	}
	return $false
}

foreach ($v in $Versions) {
	Write-Host "[$v] resolving metadata ..."
	$vj = $null

	# 1) BMCLAPI version json (same schema as the official one)
	$vj = Get-JsonCached -VersionId $v -CachePath (Join-Path $jsonCache "$v.bmcl.json") -Urls @("$mirror/$v/json")

	# 2) official manifest ->per-version json
	if (-not $vj -or -not $vj.downloads) {
		$manifest = Get-JsonCached -VersionId $v -CachePath (Join-Path $jsonCache "manifest.json") `
			-Urls @("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
		if ($manifest) {
			$e = $manifest.versions | Where-Object { $_.id -eq $v } | Select-Object -First 1
			if ($e) {
				$vj = Get-JsonCached -VersionId $v -CachePath (Join-Path $jsonCache "$v.json") -Urls @($e.url)
			}
		}
	}

	if (-not $vj -or -not $vj.downloads) { Write-Host "[$v] no metadata, skip"; continue }

	$dir = Join-Path $cacheRoot $v
	New-Item -ItemType Directory -Force -Path $dir | Out-Null
	Get-ChildItem $dir -Filter "*.part" -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue

	foreach ($kind in @("client", "server")) {
		$d = $vj.downloads.$kind
		if (-not $d) { Write-Host "[$v/$kind] no download entry, skip"; continue }
		$dest = Join-Path $dir "minecraft-$kind.jar"

		if (Test-Path $dest) {
			if ((Get-Item $dest).Length -eq $d.size -and
				(Get-FileHash -Algorithm SHA1 $dest).Hash.ToLower() -eq $d.sha1) {
				Write-Host "[$v/$kind] already present, sha1 ok"
				continue
			}
		}

		Write-Host ("[$v/$kind] fetching {0:N1} MB ..." -f ($d.size / 1MB))
		$urls = @(
			"https://launcher.mojang.com/v1/objects/$($d.sha1)/$kind.jar",
			"$mirror/$v/$kind",
			$d.url
		)
		$ok = Save-RemoteFile -Urls $urls -Dest $dest -ExpectedSize $d.size -ExpectedSha1 $d.sha1
		if ($ok) { Write-Host "[$v/$kind] OK" } else { Write-Host "[$v/$kind] FAILED" }
	}
}

Write-Host "Done."
