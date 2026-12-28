import request from '@/utils/request'

// All ledgers use RuoYi table pagination and the same MVC action handlers.
// Keep the module name separate from query fields; preserve the existing workbook form adapters.
export async function propertyRequest(resource, {method = 'GET', body, responseType = 'json'} = {}) {
  const [path, query] = resource.replace(/^\/api/, '').split('?')
  const params = new URLSearchParams(query)
  const options = {method, data: body, responseType}
  if (path === '/records') {
    const module = params.get('module')
    params.delete('module')
    for (const [from,to] of [['page','pageNum'],['size','pageSize']]) {
      if (params.has(from)) { params.set(to,params.get(from)); params.delete(from) }
    }
    const result = await request({...options, url:'/wuye/'+module+'/list',params})
    return {records:result.rows,total:result.total,totals:result.totals}
  }
  if (path === '/password' || path.startsWith('/monitor/')) return request({...options,url:path,params})
  const url = '/wuye' + path.replace(/^\/records\//, '/').replace(/\/new$/, '')
  const result = await request({...options,url,params})
  return responseType === 'blob' ? result : result.data
}
