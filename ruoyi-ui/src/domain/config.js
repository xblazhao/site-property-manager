const f = (key, label, type = 'text', extra = {}) => ({ key, label, type, ...extra });
const project = (required = true) => f('projectId', '所属项目', 'project', { required });
const month = (required = true) => f('month', '所属月份', 'month', { required });
const date = (label = '日期', required = true) => f('date', label, 'date', { required });
const money = (key, label, required = false) => f(key, label, 'number', { required, money: true, min: 0 });
const remark = f('remark', '备注', 'textarea', { full: true, list: false });
const schemas = Object.create(null);
const define = (key, title, fields, extra = {}) => {
  schemas[key] = { key, title, fields: [...(extra.noProject ? [] : [project(extra.projectRequired !== false)]), ...fields], ...extra };
};
export const C = { menus: [], schemas, define, f, project, month, date, money, remark }
