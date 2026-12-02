#Requires -Version 5.1
<#
.SYNOPSIS
    从 Android 手机把蓝牙 HCI 抓包（btsnoop_hci.log）拉下来，并立刻解析成耳机连接时序。

.DESCRIPTION
    实测结论（Redmi K60 / AOSP 16 / 未 root）：
      * persist.bluetooth.btsnooplogmode 是空的，这个 ROM 不用它
      * adb shell 读不了 /data/misc/bluetooth/logs
      * 所以「有没有抓到」只能靠文件存在性判断 -> 先 root 直取，不行就 bugreport 里翻

    流程：
      1. 找 adb，读机型/ROM
      2. 探 root；有 root 就直接看 /data/misc/bluetooth/logs
      3. 状态体检（属性只是参考，不当判据）
      4. （可选 -RestartBt）用 cmd bluetooth_manager 关开蓝牙，让抓包设置生效
      5. 等复现 -> root 直取 或 bugreport 解包
      6. 数 FE DC BA 帧；0 帧就按诊断树给下一步
      7. 存 captures\<tag>\ + metadata.json + decoded.txt

.EXAMPLE
    .\pull_btlog.ps1 -StatusOnly              # 只看状态，不抓包
    .\pull_btlog.ps1 -Tag A-pair              # 正式采集（冷启动配对）
    .\pull_btlog.ps1 -Tag C-anc -RestartBt    # 先重启蓝牙再采集
#>
[CmdletBinding()]
param(
    [string]$OutDir = (Join-Path (Get-Location) 'captures'),
    [string]$Serial,
    [string]$Tag = (Get-Date -Format 'yyyyMMdd-HHmmss'),
    [switch]$NoPrompt,
    [switch]$KeepZip,
    [switch]$StatusOnly,
    [switch]$RestartBt,
    [string]$FromSdcard
)

$ErrorActionPreference = 'Stop'
$script:pass = 0
$script:adb = $null
$script:serial = $Serial
$script:isRoot = $false

function Write-Step([string]$m) { Write-Host "==> $m" -ForegroundColor Cyan }
function Write-Ok([string]$m)   { Write-Host "    [OK] $m" -ForegroundColor Green }
function Write-Warn2([string]$m){ Write-Host "    [!]  $m" -ForegroundColor Yellow }
function Write-Err2([string]$m) { Write-Host "    [X]  $m" -ForegroundColor Red }
function Write-Dim([string]$m)  { Write-Host "    $m" -ForegroundColor DarkGray }

# adb 失败（写 stderr）不能把整个脚本打断：这里临时降级 EAP 并把 ErrorRecord 转成文本
function Adb {
    param([string[]]$ArgList, [switch]$Quiet)
    $common = @()
    if ($script:serial) { $common = @('-s', $script:serial) }
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $raw = & $script:adb @common @ArgList 2>&1
        $text = (($raw | ForEach-Object { "$_" }) -join "`n").Trim()
    } finally { $ErrorActionPreference = $prev }
    return $text
}

function Resolve-Adb {
    $c = @()
    if ($env:ANDROID_HOME)     { $c += Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' }
    if ($env:ANDROID_SDK_ROOT) { $c += Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe' }
    $c += Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
    $c += Join-Path $env:ProgramFiles 'Android\platform-tools\adb.exe'
    foreach ($x in $c) { if ($x -and (Test-Path $x)) { return $x } }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

# ---------------------------------------------------------------- 1. adb + 设备
Write-Step '定位 adb'
$script:adb = Resolve-Adb
if (-not $script:adb) {
    Write-Err2 '没找到 adb.exe'
    Write-Dim 'winget install --id Google.PlatformTools -e   或把 platform-tools 目录加进 PATH'
    exit 1
}
Write-Ok $script:adb

Write-Step '检查设备'
$devices = Adb @('devices', '-l')
$online = @($devices -split "`n" | Where-Object { $_ -match '\sdevice\b' })
if ($online.Count -eq 0) {
    Write-Err2 '没有在线设备：开开发者选项 → USB 调试 → 插线 → 手机上点“允许”'
    exit 1
}
Write-Dim ($online -join "`n    ")
if (-not $script:serial -and $online.Count -gt 1) { Write-Warn2 '多台设备，命令发往第一台；要指定加 -Serial' }

$model   = Adb @('shell', 'getprop', 'ro.product.model')
$release = Adb @('shell', 'getprop', 'ro.build.version.release')
$sdk     = Adb @('shell', 'getprop', 'ro.build.version.sdk')
$buildId = Adb @('shell', 'getprop', 'ro.build.display.id')
$flavor  = Adb @('shell', 'getprop', 'ro.build.flavor')
Write-Ok "$model / Android $release (SDK $sdk) / $buildId / $flavor"

# ---------------------------------------------------------------- 2. root
Write-Step '探 root'
# 注意：这台机器上 `adb root` 会挂死（无输出、不返回），一律不要调。
# KernelSU / SukiSU 的 su 需要带 uid 参数：`su 0 id`，且要在管理器里给 Shell(UID 2000) 授权。
$ksu = Adb @('shell', 'su 0 id') -Quiet
if ($ksu -match 'uid=0') {
    $script:isRoot = $true
    Write-Ok "root 可用：su 0 -> $ksu"
} else {
    $who = Adb @('shell', 'id') -Quiet
    if ($who -match 'uid=0') {
        $script:isRoot = $true
        Write-Ok 'adb 本身是 root'
    } else {
        Write-Warn2 "没有可用 root（su 0 返回：$ksu）。取文件只能走 bugreport。"
        Write-Dim '要开 root：SukiSU Ultra → 超级用户 → Shell(UID 2000) → 选中「超级用户」'
    }
}

# ---------------------------------------------------------------- 3. 状态体检
Write-Step '抓包状态体检'
$mode = Adb @('shell', 'getprop', 'persist.bluetooth.btsnooplogmode') -Quiet
$modeShow = if ($mode) { $mode } else { '<空 / 该 ROM 不使用此属性>' }
Write-Dim "persist.bluetooth.btsnooplogmode = $modeShow"

$sSnoop = (Adb @('shell', 'dumpsys bluetooth_manager | grep -i sSnoopLogSettingAtEnable | head -1') -Quiet) -replace '\s+', ' '
if ($sSnoop) { Write-Dim ("dumpsys: " + $sSnoop.Trim()) }

if ($script:isRoot) {
    foreach ($p in '/data/misc/bluetooth/logs', '/data/vendor/bluetooth/logs') {
        $ls = Adb @('shell', "su 0 ls -l $p 2>&1 | head -6") -Quiet
        if ($ls -and $ls -notmatch 'No such file|Permission denied') { Write-Dim "$p :`n$($ls -replace '(?m)^', '      ')" }
    }
}

if ($mode -ne 'full') {
    Write-Warn2 '属性不等于 full。在这台机器上这不代表没在抓包（ROM 不写该属性）——以日志文件是否真的产出为准。'
    Write-Dim '如果最后确实没抓到：设置 → 系统 → 开发者选项 →「启用蓝牙 HCI 信息收集日志」→ 选「已启用」→ 确认对话框 → 关开蓝牙一次'
}

if ($StatusOnly) {
    Write-Host ''
    Write-Host '  -StatusOnly：只看状态，未采集。' -ForegroundColor Cyan
    exit 0
}

# ---------------------------------------------------------------- 4. 重启蓝牙
if ($RestartBt) {
    Write-Step '重启蓝牙协议栈（让抓包设置生效）'
    $r = Adb @('shell', 'cmd bluetooth_manager disable; cmd bluetooth_manager wait-for-state:STATE_OFF') -Quiet
    if ($r -match 'Success') { Write-Ok '已关闭' } else { Write-Warn2 "关闭失败：$r" }
    Start-Sleep -Seconds 2
    $r = Adb @('shell', 'cmd bluetooth_manager enable; cmd bluetooth_manager wait-for-state:STATE_ON') -Quiet
    if ($r -match 'Success') { Write-Ok '已开启' } else { Write-Warn2 "开启失败：$r" }
}

# ---------------------------------------------------------------- 5. 复现
if ($FromSdcard) {
    Write-Step "跳过采集：从手机中转目录拉 $FromSdcard"
} elseif (-not $NoPrompt) {
    Write-Step '现在去手机上复现连接流程（做完回来按回车）'
    Write-Host @'
    一次只干一件事，用 -Tag 区分：
      A) 冷启动：系统设置里先「忘记」耳机 → 打开 App → 完整配对+连接
      B) 热连接：耳机在盒外 → App 里点连接
      C) 单功能：连接稳定后只切一次 ANC（关→开）
      D) 单功能：只改一次 EQ 预设
      E) 断开：App 里断开 / 耳机回盒
'@ -ForegroundColor DarkGray
    Read-Host '    完成后按回车继续' | Out-Null
}

# ---------------------------------------------------------------- 6. 取日志
$dest = Join-Path $OutDir $Tag
New-Item -ItemType Directory -Force -Path $dest | Out-Null
$got = $null

if ($FromSdcard) {
    Write-Step '取日志：从 /sdcard 中转（MT 管理器已以 root 复制）'
    $local = Join-Path $dest (Split-Path $FromSdcard -Leaf)
    $r = Adb @('pull', $FromSdcard, $local) -Quiet
    if ((Test-Path $local) -and (Get-Item $local).Length -gt 0) {
        $got = $local
        Write-Ok ("拉到 {0}（{1:N1} KB）" -f (Split-Path $local -Leaf), ((Get-Item $local).Length / 1KB))
    } else {
        Write-Err2 "拉不下来：$r"
        Write-Dim '确认手机上任选其一：① MT 管理器里 /sdcard/Download/btsnoop_hci.log 存在；② 用 -FromSdcard 指向你实际放的路径'
    }
}

if (-not $got -and $script:isRoot) {
    Write-Step '取日志：root 转存 /data/local/tmp 再拉'
    $stage = '/data/local/tmp/dsh_btsnoop'
    foreach ($name in @('btsnoop_hci.log', 'btsnoop_hci.log.last')) {
        $src = "/data/misc/bluetooth/logs/$name"
        $null = Adb @('shell', "su 0 cp $src $stage 2>/dev/null; su 0 chmod 644 $stage 2>/dev/null") -Quiet
        $tmp = Join-Path $dest $name
        if (Test-Path $tmp) { Remove-Item $tmp -Force }
        $null = Adb @('pull', $stage, $tmp) -Quiet
        if ((Test-Path $tmp) -and (Get-Item $tmp).Length -gt 0) {
            $kb = [math]::Round((Get-Item $tmp).Length / 1KB, 1)
            if (-not $got) { $got = $tmp; Write-Ok "取到 $name（$kb KB）" }
            else { Write-Dim "顺带取到 $name（$kb KB，上一段日志）" }
        }
        $null = Adb @('shell', "rm -f $stage") -Quiet
    }
    if (-not $got) { Write-Warn2 'root 读不到文件：目录可能是空的（说明抓包没真的开）' }
}

if (-not $got) {
    Write-Step '取日志：adb bugreport（1~3 分钟，别拔线）'
    $zip = Join-Path $dest "bugreport-$Tag.zip"
    $argv = @()
    if ($script:serial) { $argv += @('-s', $script:serial) }
    $argv += @('bugreport', $zip)
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    & $script:adb @argv 2>&1 | ForEach-Object { Write-Dim "$_" }
    $ErrorActionPreference = $prevEap

    if (Test-Path $zip) {
        Write-Ok ("bugreport: {0:N1} MB" -f ((Get-Item $zip).Length / 1MB))
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $z = [System.IO.Compression.ZipFile]::OpenRead($zip)
        try {
            $entries = @($z.Entries | Where-Object { $_.Name -like 'btsnoop*' })
            if (-not $entries) {
                Write-Warn2 'bugreport 里没有 btsnoop 文件（这个 ROM 把 /data/misc/bluetooth 从 dumpstate 里剥掉了）'
                $bt = @($z.Entries | Where-Object { $_.FullName -match 'bluetooth' } | Select-Object -First 10)
                if ($bt) { Write-Dim '蓝牙相关条目：'; $bt | ForEach-Object { Write-Dim "  $($_.FullName)" } }
            }
            foreach ($e in $entries) {
                $out = Join-Path $dest (Split-Path $e.FullName -Leaf)
                [System.IO.Compression.ZipFileExtensions]::ExtractToFile($e, $out, $true)
                Write-Ok "解出 $($e.FullName) -> $(Split-Path $out -Leaf)"
                if (-not $got) { $got = $out }
            }
        } finally { $z.Dispose() }
        if (-not $KeepZip) { Remove-Item $zip -Force -ErrorAction SilentlyContinue }
    } else {
        Write-Err2 'bugreport 没生成：USB 授权、锁屏解锁、磁盘空间都要查'
    }
}

# ---------------------------------------------------------------- 7. 收尾
([ordered]@{
    tag = $Tag; host = $env:COMPUTERNAME; model = $model; android = $release; sdk = $sdk
    build = $buildId; flavor = $flavor; rooted = $script:isRoot
    snoop_prop = $mode; snoop_dumpsys = $sSnoop
    capturedAt = (Get-Date).ToString('o')
    capture = if ($got) { Split-Path $got -Leaf } else { $null }
}) | ConvertTo-Json | Set-Content -Path (Join-Path $dest 'metadata.json') -Encoding UTF8

if (-not $got) {
    Write-Host ''
    Write-Err2 '这次没拿到日志文件。三条替代路线：'
    Write-Host @'
    1) 拿到 root（这台机器 /sdcard 有 boot.img + SukiSU，说明本来就在搞这个）：root 后 su -c 直读 /data/misc/bluetooth/logs
    2) 用 Linux 主机 + USB 蓝牙适配器：sudo btmon -w capture.btsnoop，期间 bluetoothctl 配对；输出直接喂本目录的解析器
    3) 换一台 AOSP/原生系统手机复现（bugreport 一定带 btsnoop）
'@ -ForegroundColor DarkGray
    exit 2
}

Write-Step '验证日志内容'
$parser = Join-Path $PSScriptRoot 'parse_btlog.py'
$py = (Get-Command python -ErrorAction SilentlyContinue)
$frames = -1
if ($py -and (Test-Path $parser)) {
    $env:PYTHONUTF8 = '1'
    $cnt = (& $py.Source $parser $got --count 2>&1) -join ''
    if ($cnt -match '^\d+$') { $frames = [int]$cnt }
}
if ($frames -lt 0) {
    Write-Warn2 '没跑成解析器，跳过帧数校验'
    Write-Ok "原始日志: $got"
    exit 0
}
Write-Dim "FE DC BA 控制帧：$frames"

if ($frames -eq 0) {
    Write-Host ''
    Write-Err2 '日志文件有了，但里面 0 条控制帧。诊断顺序：'
    Write-Host @'
    a) 时间对不对：文件里只有你采集之前的老数据？-> 关开蓝牙后重新抓
    b) 抓包真没开：开发者选项里选「已启用」并确认对话框，再 -RestartBt 重抓
    c) 耳机没连上/连的是另一台：确认手机蓝牙列表里耳机处于「已连接」
    d) 这代走 GATT 而不是 RFCOMM：换 btatt 视角，或换回 Windows 抓，先看有没有 btl2cap PSM 3
'@ -ForegroundColor DarkGray
    exit 3
}

Write-Step '解析'
& $py.Source $parser $got | Tee-Object -FilePath (Join-Path $dest 'decoded.txt')
Write-Ok "原始日志: $got"
Write-Ok "解析结果: $(Join-Path $dest 'decoded.txt')"
Write-Host ''
Write-Host "本次采集目录: $dest" -ForegroundColor Cyan
