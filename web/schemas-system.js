(() => {
  const C = window.WuyeConfig, { f, project, money } = C, D = C.define;
  const { select, text, area, file } = C.runtime;
  const levels = ['公司', '分公司', '项目'];
  const enabled = (label = '启用状态') => select('status', label, ['启用', '停用'], true);
  const organization = (key, label, extra = {}) => f(key, label, 'organization', extra);
  const role = (key, label, extra = {}) => f(key, label, 'role', extra);
  const account = (key, label, extra = {}) => f(key, label, 'userAccount', extra);
  const orgFields = [
    text('name', '机构名称', true),
    select('type', '机构类别', levels, true),
    organization('parentId', '上级机构'),
    text('projectCode', '外部编号'),
    text('manager', '负责人'),
    text('phone', '联系电话'),
    enabled(),
    C.remark
  ];
  const orgFilters = [
    select('type', '机构类别', levels),
    organization('parentId', '所属上级'),
    text('name', '机构名称')
  ];
  D('organizations', '组织机构', orgFields, { noProject: true, filters: orgFilters });
  D('projects', '项目档案', [
    text('name','项目名称',true),organization('parentId','所属上级',{required:true}),
    select('propertyType','项目类型',['住宅','写字楼','商业','园区','工地','综合'],true),
    text('projectCode','项目编号'),text('address','地址'),text('manager','项目负责人'),text('phone','联系电话'),enabled(),
    f('buildingArea','建筑面积（㎡）','number',{min:0}),f('startDate','服务开始日期','date'),f('endDate','服务结束日期','date'),
    {...select('capPolicy','餐饮零售付款限额',['按未付余额','营收比例'],true),initial:'按未付余额'},
    f('longitude','考勤经度','number',{advanced:true}),f('latitude','考勤纬度','number',{advanced:true}),f('radius','考勤半径（米）','number',{min:50,advanced:true}), C.remark
  ], {noProject:true,adminWrite:true,importable:true,filters:[text('name','项目名称'),organization('parentId','所属上级'),enabled()],
    formNote:'选择营收比例时，食堂和小卖部物资付款上限分别为当月核准收入的 75% 和 80%。项目考勤坐标可在更多设置中维护。'});
  D('users', '账户管理', [
    text('username', '用户名', true), text('name', '姓名', true), text('phone', '手机号'),
    enabled('启用标记'),
    organization('organizationId', '所属组织'),
    f('positionNames','启用岗位','text',{auto:true}),
    f('password', '登录密码', 'password', { requiredOnCreate: true, list: false, placeholder: '15 至 128 位，编辑时留空保留密码' })
  ], { noProject: true, formNote:'新账号需要绑定岗位后才会显示业务功能。账号调动、系统权限和受保护岗位由系统管理员维护。', filters: [text('username', '用户名'), text('name', '姓名'), text('phone', '手机号'), enabled('启用标记')] });
  D('roles', '角色管理', [
    text('roleCode', '角色编码', true), text('name', '角色名称', true),
    select('organizationType', '适用级别', levels, true), enabled(),
    f('delegatedRoleIds','可分配的下属角色','roleList',{full:true}),
    area('description', '角色说明')
  ], { noProject: true, formNote:'选择下属角色后，该岗可在任职范围内建立下属账号、调整岗位和重置密码。留空表示仅办理业务。只允许授权给下级或同级普通岗。', filters: [text('name', '角色名称'), select('organizationType', '适用级别', levels), enabled()] });
  D('positions', '岗位管理', [
    f('organizationType', '机构类型', 'select', { options: C.runtime.opts(levels), transient: true, list: false }),
    organization('organizationId', '组织机构', { required: true }),
    account('userId', '账号', { required: true, list: false }),
    role('roleId', '角色', { required: true }),
    f('accountName', '姓名', 'text', { readonly: true }),
    f('username', '用户名', 'text', { readonly: true }),
    enabled()
  ], { noProject: true, filters: [select('organizationType', '机构类别', levels), organization('organizationId', '组织机构'), role('roleId', '角色'), account('userId', '账号')] });
  D('permissionSettings', '权限设置', [
    f('name', '角色名称', 'text', { readonly: true }),
    f('organizationType', '适用级别', 'text', { readonly: true }),
    f('modules', '可见模块', 'moduleSelection', { full: true, list: false })
  ], { noProject: true, editOnly: true, help: '新账号通过岗位获得角色权限。勾选模块后，账号只能访问该岗位组织及下级项目的数据。待办中心始终可打开。' });
  D('workflowNodes', '流程节点', [
    f('flowId','所属流程','flow',{required:true}), f('version','版本','text',{auto:true}),f('nodeOrder','顺序','number',{auto:true}),
    text('nodeName','节点名称',true),f('approverRole','当前规则','text',{auto:true}),
    role('roleId','绑定角色',{list:false}), f('timeLimitHours','时限（小时）','number',{min:1,initial:24}),
    f('previousId','前一节点','node',{list:false}), f('nextId','后一节点','node',{list:false}),area('condition','审批说明')
  ], { noProject:true, filters:[text('flowName','流程名称'),text('version','版本')], formNote:'已发布流程仅支持调整角色。新增节点请先创建流程草稿。' });
  D('logs', '操作日志', [project(false), text('moduleName', '业务模块'), text('action', '操作类型'), text('operator', '操作人'), text('username', '操作账号'), text('createdAt', '操作时间'), area('detail', '操作详情')], { noProject: true, readonly: true });
})();
