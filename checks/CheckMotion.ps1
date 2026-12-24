# JDK 25 source-file mode. No Gradle, mod packaging, Fabric instance or game window.
param([string]$Meta = "$env:APPDATA/ModrinthApp/meta", [string]$Version = '26.4.1-0.20.1',
      [switch]$ControllerOnly, [string]$PickJar, [string]$AxiomJar)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$versionPath = Join-Path $Meta "versions/$Version/$Version"
$metadata = Get-Content -Raw -LiteralPath "$versionPath.json" | ConvertFrom-Json
$libraries = foreach ($library in $metadata.libraries) {
    $artifact = $library.downloads.artifact.path
    if ($library.name -match '^net\.fabricmc:fabric-loader:(.+)$') {
        $artifact = "net/fabricmc/fabric-loader/$($Matches[1])/fabric-loader-$($Matches[1]).jar"
        $loaderJar = Join-Path $Meta "libraries/$artifact"
    }
    if ($library.name -match '^net\.fabricmc:sponge-mixin:(.+)$') {
        $mixinJar = Join-Path $Meta "libraries/net/fabricmc/sponge-mixin/$($Matches[1])/sponge-mixin-$($Matches[1]).jar"
    }
    if ($library.name -match '^org\.ow2\.asm:([^:]+):(.+)$') {
        $artifact = "org/ow2/asm/$($Matches[1])/$($Matches[2])/$($Matches[1])-$($Matches[2]).jar"
    }
    if ($artifact -and $library.name -notmatch 'natives-|^net.fabricmc:(?!fabric-loader)') {
        $path = Join-Path $Meta "libraries/$artifact"
        if (Test-Path -LiteralPath $path) { $path }
    }
}
$cp = (@("$versionPath.jar") + $libraries) -join [IO.Path]::PathSeparator
$temp = Join-Path ([IO.Path]::GetTempPath()) ("placement-tweaks-check-" + [guid]::NewGuid())
$package = 'io/github/hiveko/placementtweaks/client/feature'
$folder = Join-Path $temp $package
[void][IO.Directory]::CreateDirectory($folder)
foreach ($file in 'RowPath.java','HeldLine.java','RepeatTarget.java','SlabPreview.java','Predictions.java','PredictionSource.java','PlacementFeature.java','ContinuousPlacement.java','FastPlacement.java','InteractionGuard.java') {
    Copy-Item -LiteralPath "$root/src/main/java/$package/$file" -Destination $folder
}
$handler = 'io/github/hiveko/placementtweaks/client/handler'
[void][IO.Directory]::CreateDirectory("$temp/$handler")
foreach ($file in 'PlacementRay.java','RayTraceHandler.java') {
    Copy-Item -LiteralPath "$root/src/main/java/$handler/$file" -Destination "$temp/$handler"
}
Copy-Item -LiteralPath "$PSScriptRoot/MotionCheck.java","$PSScriptRoot/BlockCheck.java","$PSScriptRoot/ControllerCheck.java","$PSScriptRoot/FastCheck.java" -Destination $folder
$mod = 'io/github/hiveko/placementtweaks'
foreach ($name in 'config/PlacementTweaksConfig.java','client/integrations/AccuratePlacement.java','client/integrations/AxiomPlacement.java','client/integrations/LeawindPlacement.java') {
    [void][IO.Directory]::CreateDirectory((Split-Path "$temp/$mod/$name"))
    Copy-Item -LiteralPath "$root/src/main/java/$mod/$name" -Destination "$temp/$mod/$name"
}
Copy-Item -LiteralPath "$PSScriptRoot/PlacementTweaks.stub" -Destination "$temp/$mod/PlacementTweaks.java"
Push-Location -LiteralPath $temp
try {
    if ($AxiomJar) {
        & java --class-path ($cp + [IO.Path]::PathSeparator + $AxiomJar) "$folder/ControllerCheck.java" axiom
        if ($LASTEXITCODE) { throw 'Axiom menu checks failed' }
        return
    }
    if ($PickJar) {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $loader = [IO.Compression.ZipFile]::OpenRead($loaderJar)
        try {
            $extras = @($loader.Entries | Where-Object FullName -Like 'META-INF/jars/mixinextras-fabric-*.jar')
            if ($extras.Count -ne 1) { throw 'Expected one MixinExtras library' }
            [IO.Compression.ZipFileExtensions]::ExtractToFile($extras[0], "$temp/extras.jar")
        } finally { $loader.Dispose() }
        $lw = [IO.Compression.ZipFile]::OpenRead($PickJar)
        try {
            $reader = [IO.StreamReader]::new($lw.GetEntry('leawind_third_person.mixins.json').Open())
            try { $other = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
        } finally { $lw.Dispose() }
        $ours = Get-Content -Raw -LiteralPath "$root/src/main/resources/placement-tweaks.client.mixins.json" | ConvertFrom-Json
        if ($other.client -notcontains 'interaction.MinecraftInteractionMixin') { throw 'Leawind pick registration' }
        $other.client = @('interaction.MinecraftInteractionMixin')
        $ours.client = @('HeldUseMixin')
        [IO.File]::WriteAllText("$temp/other.json", ($other | ConvertTo-Json -Depth 10))
        [IO.File]::WriteAllText("$temp/ours.json", ($ours | ConvertTo-Json -Depth 10))
        $hooks = "$temp/$mod/client/mixin"
        [void][IO.Directory]::CreateDirectory($hooks)
        Copy-Item -LiteralPath "$root/src/main/java/$mod/client/mixin/HeldUseMixin.java","$PSScriptRoot/PickOrderCheck.java" -Destination $hooks
        $hookPath = ($cp,$PickJar,$mixinJar,"$temp/extras.jar",$temp) -join [IO.Path]::PathSeparator
        foreach ($order in 'ours','other') {
            & java --class-path $hookPath "$hooks/PickOrderCheck.java" $order
            if ($LASTEXITCODE) { throw "Pick order failed with $order first" }
        }
        return
    }
    if (!$ControllerOnly) {
        & java --class-path $cp "$folder/MotionCheck.java"
        if ($LASTEXITCODE -ne 0) { throw 'Motion checks failed' }
        & java --class-path $cp "$folder/BlockCheck.java"
        if ($LASTEXITCODE -ne 0) { throw 'Block checks failed' }
        & java --class-path $cp "$folder/FastCheck.java"
        if ($LASTEXITCODE -ne 0) { throw 'Fast placement checks failed' }
    }
    & java --class-path $cp "$folder/ControllerCheck.java"
    if ($LASTEXITCODE -ne 0) { throw 'Controller checks failed' }
} finally {
    Pop-Location
}
