// HP Silva — app de Windows (Electron)
const { app, BrowserWindow, ipcMain, screen, Menu, shell } = require('electron');
const path = require('path');
const fs = require('fs');

app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');
if (process.platform === 'win32') app.setAppUserModelId('com.hpsilva.cronometro');

// Só uma cópia do programa aberta por vez
if (!app.requestSingleInstanceLock()) { app.quit(); }

let main = null, mini = null;
const prefsFile = () => path.join(app.getPath('userData'), 'janelas.json');
function loadPrefs() { try { return JSON.parse(fs.readFileSync(prefsFile(), 'utf8')); } catch { return {}; } }
function savePrefs(p) { try { fs.writeFileSync(prefsFile(), JSON.stringify(p)); } catch {} }
let prefs = {};

const webPrefs = {
  preload: path.join(__dirname, 'preload.js'),
  contextIsolation: true,
  nodeIntegration: false,
  sandbox: true,
  backgroundThrottling: false   // o tempo continua certo com a janela escondida
};

function createMain() {
  const b = prefs.main || {};
  main = new BrowserWindow({
    width: b.width || 1000, height: b.height || 860, x: b.x, y: b.y,
    minWidth: 380, minHeight: 420,
    title: 'HP Silva',
    backgroundColor: '#0a1117',
    icon: path.join(__dirname, 'build', 'icon.png'),
    autoHideMenuBar: true,
    show: false,
    webPreferences: webPrefs
  });
  main.removeMenu();
  main.loadFile(path.join(__dirname, 'app', 'index.html'));
  main.once('ready-to-show', () => main.show());
  main.on('close', () => { prefs.main = main.getNormalBounds(); savePrefs(prefs); });
  main.on('closed', () => { main = null; if (mini) mini.destroy(); app.quit(); });
  // Links externos abrem no navegador padrão
  main.webContents.setWindowOpenHandler(({ url }) => { shell.openExternal(url); return { action: 'deny' }; });
}

function createMini() {
  if (mini) { mini.show(); mini.focus(); return; }
  const wa = screen.getPrimaryDisplay().workArea;
  const b = prefs.mini || {};
  const w = b.width || 360, h = b.height || 150;
  mini = new BrowserWindow({
    width: w, height: h,
    x: b.x ?? (wa.x + wa.width - w - 24),
    y: b.y ?? (wa.y + wa.height - h - 24),
    minWidth: 200, minHeight: 80,
    frame: false, resizable: true, maximizable: false, fullscreenable: false,
    alwaysOnTop: true, skipTaskbar: false,
    title: 'HP Silva — mini',
    backgroundColor: '#0f1a24',
    icon: path.join(__dirname, 'build', 'icon.png'),
    webPreferences: webPrefs
  });
  // Nível mais alto: fica por cima até de programas em tela cheia
  mini.setAlwaysOnTop(true, 'screen-saver');
  mini.setVisibleOnAllWorkspaces(true);
  mini.loadFile(path.join(__dirname, 'app', 'mini.html'));
  const remember = () => { if (mini) { prefs.mini = mini.getBounds(); savePrefs(prefs); } };
  mini.on('moved', remember);
  mini.on('resized', remember);
  mini.on('closed', () => { mini = null; if (main) { main.show(); main.focus(); } });
  if (main) main.hide();
}

ipcMain.on('open-mini', () => createMini());
ipcMain.on('close-mini', () => { if (mini) mini.close(); });
ipcMain.on('set-ontop', (_e, on) => { if (main) main.setAlwaysOnTop(!!on, 'floating'); });
ipcMain.on('state', (_e, s) => { if (mini) mini.webContents.send('state', s); });
ipcMain.on('cmd', (_e, c) => { if (main) main.webContents.send('cmd', String(c)); });

app.on('second-instance', () => {
  if (mini) { mini.show(); mini.focus(); }
  else if (main) { if (main.isMinimized()) main.restore(); main.show(); main.focus(); }
});

app.whenReady().then(() => {
  Menu.setApplicationMenu(null);
  prefs = loadPrefs();
  createMain();
});
app.on('window-all-closed', () => app.quit());
