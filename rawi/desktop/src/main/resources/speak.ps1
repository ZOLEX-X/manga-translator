# Reads a UTF-8 text file aloud with a Windows voice for the language. Used by Rawi's read aloud.
# Exit code 3: Windows has no voice for the language.
param([string]$TextPath, [string]$Lang, [double]$Rate = 1.0)
$ErrorActionPreference = 'Stop'
# Rawi shows this one line if reading fails.
trap { [Console]::Out.WriteLine($_.Exception.Message); exit 1 }
$text = [IO.File]::ReadAllText($TextPath, [Text.Encoding]::UTF8)

# The Windows 10 and 11 voices, which include the voices of languages added in Settings.
$playing = $false
try {
    Add-Type -AssemblyName System.Runtime.WindowsRuntime
    $null = [Windows.Media.SpeechSynthesis.SpeechSynthesizer, Windows.Media.SpeechSynthesis, ContentType = WindowsRuntime]
    $voice = [Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices |
        Where-Object { $_.Language -like "$Lang*" } | Select-Object -First 1
    if ($voice) {
        $synth = New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer
        $synth.Voice = $voice
        try { $synth.Options.SpeakingRate = $Rate } catch { }
        $asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
            $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
                $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
        } | Select-Object -First 1
        $task = $asTask.MakeGenericMethod([Windows.Media.SpeechSynthesis.SpeechSynthesisStream]).Invoke(
            $null, @($synth.SynthesizeTextToStreamAsync($text)))
        $null = $task.Wait(-1)
        $memory = New-Object System.IO.MemoryStream
        [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($task.Result).CopyTo($memory)
        $memory.Position = 0
        $playing = $true
        (New-Object System.Media.SoundPlayer $memory).PlaySync()
        exit 0
    }
} catch {
    # Playback had started: don't read the page twice.
    if ($playing) { throw }
}

# The older desktop voices.
Add-Type -AssemblyName System.Speech
$speaker = New-Object System.Speech.Synthesis.SpeechSynthesizer
$installed = $speaker.GetInstalledVoices() |
    Where-Object { $_.Enabled -and $_.VoiceInfo.Culture.Name -like "$Lang*" } | Select-Object -First 1
if (-not $installed) { exit 3 }
$speaker.SelectVoice($installed.VoiceInfo.Name)
$speaker.Rate = [Math]::Max(-10, [Math]::Min(10, [int][Math]::Round(($Rate - 1) * 10)))
$speaker.Speak($text)
