dism.exe /online /enable-feature /featurename:Microsoft-Windows-Subsystem-Linux /all /norestart | Tee-Object -FilePath "D:\breed-anging\ai\setup\wsl-setup.log" -Append
dism.exe /online /enable-feature /featurename:VirtualMachinePlatform /all /norestart | Tee-Object -FilePath "D:\breed-anging\ai\setup\wsl-setup.log" -Append
wsl --install --no-distribution 2>&1 | Tee-Object -FilePath "D:\breed-anging\ai\setup\wsl-setup.log" -Append
Write-Output "=== DONE ===" | Tee-Object -FilePath "D:\breed-anging\ai\setup\wsl-setup.log" -Append
