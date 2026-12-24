# Check signatures, then transform the client class in memory without starting the game.
param([string]$Meta = "$env:APPDATA/ModrinthApp/meta", [string]$Version = '26.4.1-0.20.1',
      [Parameter(Mandatory)][string]$Mods)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$resources = "$root/src/main/resources"
$manifest = Get-Content -Raw -LiteralPath "$resources/fabric.mod.json" | ConvertFrom-Json
if ($manifest.mixins -notcontains 'placement-tweaks.client.mixins.json') { throw 'Missing mixin file' }
$mixin = Get-Content -Raw -LiteralPath "$resources/placement-tweaks.client.mixins.json" | ConvertFrom-Json
$folder = "$root/src/main/java/" + $mixin.package.Replace('.', '/')
foreach ($name in 'HeldUseMixin','PlacedBlockMixin','PredictionMixin') {
    if ($mixin.client -notcontains $name -or !(Test-Path -LiteralPath "$folder/$name.java")) {
        throw "Unregistered mixin $name"
    }
}
function Read-Disassembly([string]$Jar, [string]$Name) {
    $data = & javap -p -c -classpath $Jar $Name
    if ($LASTEXITCODE) { throw "Cannot inspect $Name" }
    return ($data -join [Environment]::NewLine)
}
function Find-ModJar([string]$Pattern) {
    $files = @(Get-ChildItem -LiteralPath $Mods -File -Filter $Pattern)
    if ($files.Count -ne 1) { throw "Expected one $Pattern" }
    return $files[0].FullName
}
$game = "$Meta/versions/$Version/$Version.jar"
$mc = Read-Disassembly $game 'net.minecraft.client.Minecraft'
$keyCode = [regex]::Match($mc,'(?s)void handleKeybinds\(\);.*?\r?\n\r?\n').Value
if ([regex]::Matches($keyCode,'Method startUseItem:\(\)V').Count -ne 2 -or
    [regex]::Matches($keyCode,'getfield[^\n]+rightClickDelay:I').Count -ne 1) { throw 'Use hooks changed' }
$hook = Get-Content -Raw -LiteralPath "$folder/HeldUseMixin.java"
if (!$mc.Contains('private void pick(float);') -or
    [regex]::Matches($mc, 'Method pick:\(F\)V').Count -lt 2 -or
    !$hook.Contains('@Inject(method = "pick(F)V", at = @At("RETURN"))') -or
    !$hook.Contains('ContinuousPlacement.sample((Minecraft) (Object) this)')) { throw 'Frame/tick pick hook changed' }
# Fast placement observes just the first call. The row controller needs both calls.
$press = [regex]::Match($hook, '(?s)@Inject\([^{]*?placementtweaks\$press\(').Value
$retry = [regex]::Match($hook, '(?s)@Inject\([^{]*?placementtweaks\$newClick\(').Value
if (!$press.Contains('startUseItem()V') -or $press -notmatch 'ordinal\s*=\s*0\b') { throw 'Missing initial press' }
if (!$retry.Contains('startUseItem()V') -or $retry -match 'ordinal\s*=' -or $retry -notmatch 'require\s*=\s*2\b') {
    throw 'Missing held retry'
}
$block = Read-Disassembly $game 'net.minecraft.world.item.BlockItem'
if (!$block.Contains('InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext);')) { throw 'BlockItem.place' }
$world = Read-Disassembly $game 'net.minecraft.client.multiplayer.ClientLevel'
if (!$world.Contains('void handleBlockChangedAck(int);') -or !$world.Contains('BlockStatePredictionHandler blockStatePredictionHandler;') -or
    !$world.Contains('BlockStatePredictionHandler.endPredictionsUpTo:')) { throw 'Prediction hooks changed' }
$axiom = Find-ModJar 'Axiom-*.jar'
$cap = Read-Disassembly $axiom 'com.moulberry.axiom.capabilities.Capability'
foreach ($mode in 'FAST_PLACE','ANGEL_PLACEMENT','REPLACE_MODE','TINKER','FORCE_PLACE','INFINITE_REACH') {
    if (!$cap.Contains("Capability $mode;")) { throw $mode }
}
$sym = Read-Disassembly $axiom 'com.moulberry.axiom.capabilities.BuildSymmetry'
if (!$cap.Contains('public boolean isEnabled();') -or !$sym.Contains('public static boolean isActive();')) { throw 'Axiom methods' }
$abp = Read-Disassembly (Find-ModJar 'AccurateBlockPlacement*.jar*') 'net.clayborn.accurateblockplacement.AccurateBlockPlacementMod'
if ($abp -notmatch 'public static (volatile )?boolean isAccurateBlockPlacementEnabled;') { throw 'ABP switch' }
$lw = Find-ModJar 'leawind_third_person*.jar'
$event = Read-Disassembly $lw 'io.github.leawind.thirdperson.internal.bridge.events.BeforeInteractionEvent'
$interaction = Read-Disassembly $lw 'io.github.leawind.thirdperson.internal.bridge.mixin.interaction.MinecraftInteractionMixin'
if (!$event.Contains('public static void emit();') -or !$interaction.Contains('BeforeInteractionEvent.emit:()V')) { throw 'Leawind event' }
if (!$hook.Contains('@Mixin(value = Minecraft.class, priority = 1100)')) { throw 'HeldUse priority changed' }
Write-Output 'PASS registrations, pick, use and prediction targets, Axiom, ABP and Leawind signatures'
& "$PSScriptRoot/CheckMotion.ps1" -Meta $Meta -Version $Version -PickJar $lw
& "$PSScriptRoot/CheckMotion.ps1" -Meta $Meta -Version $Version -AxiomJar $axiom
