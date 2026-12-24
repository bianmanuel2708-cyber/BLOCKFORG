const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('blockforge', {
  login: () => ipcRenderer.invoke('account:login'),
  launch: (options) => ipcRenderer.invoke('game:launch', options),
  onStatus: (callback) => ipcRenderer.on('launcher:status', (_event, data) => callback(data)),
  onCode: (callback) => ipcRenderer.on('launcher:code', (_event, data) => callback(data))
});