#Requires -Version 5.1
<#
.SYNOPSIS
    30 秒自检：确认「造包 -> 解析 -> 验认证」这条工具链是通的，再去抓真机日志。

.DESCRIPTION
    它验的是工具，不是耳机。四项全 PASS 只说明：
      * btsnoop 读取 / L2CAP 重组 / FE DC BA 切帧都正常
      * opcode 名字表对得上
      * SAFER+ 实现和 Java 参考实现一致
    不说明任何关于 Redmi Buds 8 Pro 的事实 —— 那是真机日志才能回答的。

.EXAMPLE
    .\selftest.ps1
    .\selftest.ps1 -KeepDemo        # 保留生成的 demo 文件
#>
[CmdletBinding()]
param(
    [string]$Python = 'python',
    [switch]$KeepDemo
)

$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$env:PYTHONUTF8 = '1'
$script:pass = 0
$script:fail = 0

function Check([string]$name, [bool]$ok, [string]$detail) {
    if ($ok) {
        Write-Host ("  [PASS] {0}" -f $name) -ForegroundColor Green
        $script:pass++
    } else {
        Write-Host ("  [FAIL] {0}" -f $name) -ForegroundColor Red
        if ($detail) { Write-Host ("         {0}" -f $detail) -ForegroundColor DarkGray }
        $script:fail++
    }
}

function Run([string]$script, [string[]]$argv = @()) {
    $path = Join-Path $here $script
    Push-Location $here            # 子脚本按相对路径读写，必须钉在工作目录
    try {
        $out = & $Python $path @argv 2>&1 | Out-String
        return @{ out = $out; code = $LASTEXITCODE }
    } finally { Pop-Location }
}

Write-Host "==> 0/4 环境" -ForegroundColor Cyan
$pyv = (& $Python --version 2>&1 | Out-String).Trim()
Check 'python 可用' ($LASTEXITCODE -eq 0 -and $pyv) $pyv
Write-Host ("    {0}" -f $pyv) -ForegroundColor DarkGray

Write-Host "==> 1/4 认证算法 vs Java 参考向量（真实验证，非自证）" -ForegroundColor Cyan
$r = Run 'auth.py'
$okCount = ([regex]::Matches($r.out, '\[OK \]')).Count
Check "4 组向量全中（实际 $okCount/4）" ($r.code -eq 0 -and $okCount -eq 4) ($r.out.Trim())
if ($okCount -lt 4) { Write-Host $r.out -ForegroundColor DarkGray }

Write-Host "==> 2/4 造合成抓包" -ForegroundColor Cyan
$demo = Join-Path $here 'demo_btsnoop_hci.log'
if (Test-Path $demo) { Remove-Item $demo -Force }
$r = Run 'make_demo_capture.py' @('demo_btsnoop_hci.log')
Check 'demo 文件生成' ((Test-Path $demo) -and (Get-Item $demo).Length -gt 500) $r.out.Trim()

Write-Host "==> 3/4 解析（重组 + 切帧）" -ForegroundColor Cyan
$r = Run 'parse_btlog.py' @('demo_btsnoop_hci.log')
$o = $r.out
$checks = [ordered]@{
    '认出 RFCOMM 通道 (psm=0x0003)'      = $o -match 'psm=0x0003'
    '解出 AUTH_CHALLENGE'                = $o -match 'AUTH_CHALLENGE'
    '解出 AUTH_CONFIRM'                  = $o -match 'AUTH_CONFIRM'
    '解出 GET_DEVICE_INFO'               = $o -match 'GET_DEVICE_INFO'
    '解出 NOTIFY_CONFIG'                 = $o -match 'NOTIFY_CONFIG'
    '300B 大包跨 ACL 分片重组成功'        = $o -match 'len=300'
    'BLE ATT 噪声被正确忽略'              = -not ($o -match 'cid=0x0004')
}
foreach ($k in $checks.Keys) { Check $k $checks[$k] '' }
if ($r.code -ne 0) { Write-Host $o -ForegroundColor DarkGray }

Write-Host "==> 4/4 握手校验链路（取帧 -> 复算 -> 比对）" -ForegroundColor Cyan
$r = Run 'verify_auth.py' @('demo_btsnoop_hci.log')
Check 'demo 上能走通 MATCH 流程' ($r.code -eq 0 -and $r.out -match '\[MATCH\]') $r.out.Trim()

if (-not $KeepDemo) {
    Write-Host ''
    Write-Host "    提示：demo_btsnoop_hci.log 是假数据，读懂了就可以删。" -ForegroundColor DarkGray
}

Write-Host ''
if ($script:fail -eq 0) {
    Write-Host ("全部通过（{0} 项）。工具链没问题，可以开始抓真机。" -f $script:pass) -ForegroundColor Green
    Write-Host '  下一步：.\pull_btlog.ps1 -Tag A-pair   （手机先开「蓝牙 HCI 信息收集日志」并关开一次蓝牙）' -ForegroundColor Cyan
    exit 0
}
Write-Host ("失败 {0} 项 / 通过 {1} 项。先修工具链，别去抓真机 —— 否则分不清是抓包问题还是解析问题。" -f $script:fail, $script:pass) -ForegroundColor Red
exit 1
