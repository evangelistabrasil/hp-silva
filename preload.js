const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('hp', {
  openMini: () => ipcRenderer.send('open-mini'),
  closeMini: () => ipcRenderer.send('close-mini'),
  setOnTop: on => ipcRenderer.send('set-ontop', !!on),
  sendState: s => ipcRenderer.send('state', s),
  cmd: c => ipcRenderer.send('cmd', String(c)),
  onCmd: fn => ipcRenderer.on('cmd', (_e, c) => fn(c)),
  onState: fn => ipcRenderer.on('state', (_e, s) => fn(s))
});
