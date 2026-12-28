import axios from 'axios'

// 创建axios实例
const service = axios.create({
  // axios中请求配置有baseURL选项，表示请求URL公共部分
  baseURL: import.meta.env.VITE_APP_BASE_API,
  // 超时
  timeout: 30000,
  headers: { 'Content-Type': 'application/json;charset=utf-8' }
})

// The HttpOnly credential stays out of Pinia, JavaScript and browser storage.
service.interceptors.request.use(config => {
  config.headers['X-Wuye-Request'] = '1'
  if (['post','put','delete'].includes(config.method) && !config.headers['X-Request-Id']) {
    config.headers['X-Request-Id'] = Array.from(crypto.getRandomValues(new Uint8Array(16)),
      byte=>byte.toString(16).padStart(2,'0')).join('')
  }
  const account = sessionStorage.getItem('wuye_account')
  if (account && config.url !== '/login') config.headers['X-Wuye-User'] = account
  return config
})
service.interceptors.response.use(response => response.data, async error => {
  const response = error.response
  if (response?.status === 401 && error.config?.url !== '/login') {
    window.dispatchEvent(new Event('wuye:expired'))
  }
  let data = response?.data
  if (data instanceof Blob) {
    try { data = JSON.parse(await data.text()) } catch { data = null }
  }
  const message = data?.error || data?.msg || data?.message || ('请求失败（' + (response?.status || '网络异常') + '）')
  throw new Error(message)
})
export default service
