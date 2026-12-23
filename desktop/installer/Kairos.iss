; The Windows installer. CI builds it with:
;   ISCC /DAppVersion=0.1.<run> /DAppDir=<the createDistributable folder> /DOutDir=<folder> Kairos.iss
; It installs for the current user only, closes a running Kairos itself, and removes the older .msi install.
; Records live in %APPDATA%\Kairos and are never touched, by installing or by uninstalling.

#define RunKey "Software\Microsoft\Windows\CurrentVersion\Run"

[Setup]
; Never change this: it is how a newer Setup finds the installed copy.
AppId={{D7C0B1E4-5A39-4F6E-B8A2-9E41C3F7A605}
AppName=Kairos
AppVersion={#AppVersion}
AppPublisher=Kairos
DefaultDirName={localappdata}\Programs\Kairos
DisableDirPage=yes
DisableProgramGroupPage=yes
DisableReadyPage=yes
PrivilegesRequired=lowest
OutputDir={#OutDir}
OutputBaseFilename=Kairos-Windows-Setup
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
UninstallDisplayName=Kairos
UninstallDisplayIcon={app}\Kairos.exe
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
; Closing Kairos is done by the code below, which works for a window hidden in the tray and in a silent update.
CloseApplications=no

[InstallDelete]
; A new build has differently named jars; the old ones must not stay beside them.
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "{#AppDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{userprograms}\Kairos"; Filename: "{app}\Kairos.exe"
Name: "{userdesktop}\Kairos"; Filename: "{app}\Kairos.exe"

[Run]
Filename: "{app}\Kairos.exe"; Description: "Open Kairos"; Flags: nowait postinstall skipifsilent
; A silent update (the app's "Install now") puts Kairos back if it was running.
Filename: "{app}\Kairos.exe"; Flags: nowait; Check: RelaunchAfterSilent

[Code]
var
  WasRunning: Boolean;

function MsiEnumRelatedProducts(UpgradeCode: String; Reserved, Index: Cardinal; ProductCode: String): Cardinal;
  external 'MsiEnumRelatedProductsW@msi.dll stdcall setuponly';

function KairosRunning: Boolean;
var
  Code: Integer;
begin
  Result := Exec(ExpandConstant('{cmd}'), '/C tasklist /FI "IMAGENAME eq Kairos.exe" /NH | find /I "Kairos.exe" >NUL',
    '', SW_HIDE, ewWaitUntilTerminated, Code) and (Code = 0);
end;

{ Asks first, so the app saves what it is recording; ends it only if it does not answer (older builds do not know the request). }
function CloseKairos: Boolean;
var
  Code, I: Integer;
  Request: String;
begin
  Result := KairosRunning;
  if not Result then exit;
  Request := ExpandConstant('{userappdata}\Kairos\quit.request');
  SaveStringToFile(Request, '', False);
  for I := 1 to 20 do
  begin
    Sleep(500);
    if not KairosRunning then
    begin
      Log('Kairos quit when asked');
      break;
    end;
  end;
  DeleteFile(Request);
  if KairosRunning then
  begin
    Log('Kairos did not quit; ending it');
    Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM Kairos.exe', '', SW_HIDE, ewWaitUntilTerminated, Code);
    Sleep(1500);
  end;
end;

{ The builds before this installer were .msi packages with this upgrade code. Left alone they would be a second Kairos. }
procedure RemoveMsiInstall;
var
  Code, I: Integer;
  Product: String;
begin
  for I := 1 to 5 do
  begin
    SetLength(Product, 39);
    if MsiEnumRelatedProducts('{6B3F1D52-7A0E-4C8B-9F21-3D5E8A4C7B10}', 0, 0, Product) <> 0 then exit;
    Exec(ExpandConstant('{sys}\msiexec.exe'), '/x ' + Copy(Product, 1, 38) + ' /qn /norestart', '', SW_HIDE, ewWaitUntilTerminated, Code);
    Log(Format('Removed the old .msi install, msiexec returned %d', [Code]));
    if Code <> 0 then exit;
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  WasRunning := CloseKairos;
  RemoveMsiInstall;
  Result := '';
end;

function RelaunchAfterSilent: Boolean;
begin
  Result := WizardSilent and WasRunning;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  { "Start with Windows" is the app's own switch. If it is on, point it at this copy now, before the next sign-in. }
  if (CurStep = ssPostInstall) and RegValueExists(HKCU, '{#RunKey}', 'Kairos') then
    RegWriteStringValue(HKCU, '{#RunKey}', 'Kairos', '"' + ExpandConstant('{app}\Kairos.exe') + '" --hidden');
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usUninstall then
  begin
    CloseKairos;
    RegDeleteValue(HKCU, '{#RunKey}', 'Kairos');
  end;
end;
