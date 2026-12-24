const { app, BrowserWindow, ipcMain, shell } = require('electron');
const path = require('path');
const fs = require('fs');
const { Client } = require('minecraft-launcher-core');
const { Authflow, Titles } = require('prismarine-auth');
let win;
let account = null;
function status(message, kind='info') { if (win && !win.isDestroyed()) win.webContents.send('launcher:status', {message, kind}); }
function createWindow() {
  win = new BrowserWindow({ width:1440, height:900, minWidth:1100, minHeight:700, backgroundColor:'#09090d', title:'BLOCKFORGE', autoHideMenuBar:true, webPreferences:{preload:path.join(__dirname,'preload.cjs'),contextIsolation:true,nodeIntegration:false,sandbox:true} });
  win.loadFile(path.join(__dirname,'index.html'));
}
app.whenReady().then(()=>{createWindow();app.on('activate',()=>{if(BrowserWindow.getAllWindows().length===0)createWindow();});});
app.on('window-all-closed',()=>{if(process.platform!=='darwin')app.quit();});

ipcMain.handle('account:login', async () => {
  try {
    status('Preparando inicio de sesión oficial de Microsoft…');
    const cache = path.join(app.getPath('userData'),'auth-cache');
    fs.mkdirSync(cache,{recursive:true});
    const flow = new Authflow('blockforge-user',cache,{flow:'live',authTitle:Titles.MinecraftJava,deviceType:'Win32'}, data => {
      if (win && !win.isDestroyed()) win.webContents.send('launcher:code', {userCode:data.user_code, verificationUri:data.verification_uri, message:data.message});
      if (data.verification_uri) shell.openExternal(data.verification_uri);
    });
    const result = await flow.getMinecraftJavaToken({fetchProfile:true});
    if (!result.profile || !result.profile.id || !result.token) throw new Error('La cuenta no tiene un perfil de Minecraft Java disponible.');
    account = {token:result.token, profile:result.profile};
    status('Sesión iniciada: '+result.profile.name,'success');
    return {ok:true,name:result.profile.name};
  } catch (e) {
    status('No se pudo iniciar sesión: '+e.message,'error');
    return {ok:false,error:e.message};
  }
});

ipcMain.handle('game:launch', async (_event, options={}) => {
  try {
    if (!account) return {ok:false,error:'Primero conecta una cuenta Microsoft que tenga Minecraft Java.'};
    const version = String(options.version || '1.21.1').trim();
    if (!/^\d+\.\d+(\.\d+)?$/.test(version)) return {ok:false,error:'Versión no válida.'};
    const ram = Math.max(2,Math.min(16,Number(options.ram)||4));
    const root = path.join(app.getPath('userData'),'minecraft');
    fs.mkdirSync(root,{recursive:true});
    status('Preparando Minecraft Java '+version+'…');
    const launcher = new Client();
    launcher.on('debug', line=>status(String(line).slice(-220)));
    launcher.on('download-status', data=>status('Descargando archivos del juego… '+JSON.stringify(data).slice(0,120)));
    launcher.on('progress', data=>status('Instalando archivos… '+JSON.stringify(data).slice(0,120)));
    launcher.on('data', data=>status(String(data).slice(-220)));
    launcher.on('close', code=>status('Minecraft se cerró (código '+code+').'));
    launcher.on('error', err=>status('Error del juego: '+err.message,'error'));
    const authorization = {
      access_token: account.token,
      client_token: 'BLOCKFORGE',
      uuid: account.profile.id,
      name: account.profile.name,
      user_properties: '{}',
      meta: {type:'msa',demo:false}
    };
    await launcher.launch({
      authorization,
      root,
      version:{number:version,type:'release'},
      memory:{max:ram+'G',min:'2G'},
      overrides:{detached:false}
    });
    status('Minecraft está iniciando. La primera descarga puede tardar varios minutos.','success');
    return {ok:true};
  } catch(e) {
    status('No se pudo iniciar Minecraft: '+e.message,'error');
    return {ok:false,error:e.message};
  }
});