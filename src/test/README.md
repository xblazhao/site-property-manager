# 若依版回归测试

## 常规构建

在源码根目录安装 JDK 17+ 和 Node.js 22+ 后执行。Windows 使用 Maven Wrapper，Linux 或 macOS 把第一行换成 `sh ./mvnw clean verify`。常规测试不读取生产数据库。

```powershell
.\mvnw.cmd clean verify
npm --prefix ruoyi-ui ci
npm --prefix ruoyi-ui test
npm --prefix ruoyi-ui run build:prod
```

Java 测试覆盖采购明细金额、验收、结算、报表、组织结构、会话和请求处理。前端测试核对数据库菜单、模块权限、字段和审批配置、路由组件存在性、Vue 模板编译及两步审批界面。ECharts 使用真实 SVG 渲染测试，覆盖跨年半年趋势、收缴率、项目服务量和长周期缩放。

## 独立 MySQL 8 集成测试

每组使用不同的本机空库。连接必须显式写出 127.0.0.1 和端口，库名以 `wuye_test_` 开头。三个测试类会检查空库。请勿连接正式或正在演示的数据库。

先在专用测试终端配置 `DB_USERNAME`、`DB_PASSWORD` 和 15 至 128 位临时 `APP_BOOTSTRAP_ADMIN_PASSWORD`。账号需要空库上的迁移及读写权限。以下示例假设已建好四个空库。

```powershell
$env:APP_INITIALIZE_DEMO='true'
$env:DB_URL='jdbc:mysql://127.0.0.1:3306/wuye_test_domain?serverTimezone=Asia/Shanghai'
.\mvnw.cmd "-Dtest=BusinessServiceMySqlIT" test

$env:APP_INITIALIZE_DEMO='false'
$env:DB_URL='jdbc:mysql://127.0.0.1:3306/wuye_test_prod?serverTimezone=Asia/Shanghai'
.\mvnw.cmd "-Dtest=ProductionInitializationMySqlIT" test

$env:APP_INITIALIZE_DEMO='true'
$env:DB_URL='jdbc:mysql://127.0.0.1:3306/wuye_test_http?serverTimezone=Asia/Shanghai'
.\mvnw.cmd "-Dtest=RuoYiPropertyMySqlIT" test
```

| 测试类 | 验收范围 |
| --- | --- |
| BusinessServiceMySqlIT | 分级开户、跨组织限制、兼岗保护、权限回收、按钮按项目授权、资料角色限制、审批版本、工单巡检、收费、宿舍、库存与财务 |
| ProductionInitializationMySqlIT | 正式空库、实名经办、独立审批、工资、凭证、流程版本和重启后原审批记录 |
| RuoYiPropertyMySqlIT | 启动真实 Spring 上下文，使用 MockMvc 和 Spring Security 过滤链，核对 40 个入口、列表分页、收货前置校验、两次审批、驳回重提、附件和动态去重 |

### 中间件联调

另设专用测试 Redis 数据库、RabbitMQ vhost、签名密钥及全新 ES 索引。先按 [中间件手册](../../docs/若依架构与中间件.md) 配好测试端点与认证环境变量。不要与正在使用的实例共用 vhost 或索引。

```powershell
$env:RUOYI_TOKEN_STORE='redis'
$env:WUYE_MQ_ENABLED='true'
$env:RABBITMQ_VHOST='/wuye_test_01'
$env:WUYE_ES_ENABLED='true'
$env:WUYE_ES_INDEX='wuye-isolated-test-01'
$env:DB_URL='jdbc:mysql://127.0.0.1:3306/wuye_test_services?serverTimezone=Asia/Shanghai'
.\mvnw.cmd "-Dtest=RuoYiPropertyMySqlIT" test
```

启用 Redis 时测试会使用相同请求标识再次写入并断言返回 409。启用 ES 时要求同步完成且响应引擎是 Elasticsearch，不能仅依赖本地回退通过。MQ 启用时等待真实消费者落库后再校验三条采购动态。测试完成后由维护者清理本次创建的专用测试资源。

## 浏览器和升级验证

1. 用 Vite 开发服务器、生产 dist 各执行一次。管理员打开运营看板，切换 ECharts 图表和项目类型，验证数值。检查所有菜单和新增表单，在手机宽度测试侧栏、搜索和列表。
2. 工地后勤申请采购，独立审核人批准，后勤实际收货，财务按实收金额发起第二次审批。终审前后分别记录库存、累计付款和资金余额。验证资料和凭证下载。
3. 在另一项目用物业客服角色搜索同一商品，应无越权结果。搜索本项目工单可以打开详情。检查兼岗账号只有授权项目可执行受限操作。
4. 在隔离环境停止 ES、Redis、RabbitMQ，分别确认授权检索回退、认证失败和通知待投递。恢复后核对索引、会话重新登录和通知唯一性。
5. 用 2.0.0 创建含旧账号、岗位、待批采购单和附件的测试库，停写备份后启动新版。统计四张目录表加剩余业务表的总数，验证旧账号登录、审批继续办理、附件字节一致。
