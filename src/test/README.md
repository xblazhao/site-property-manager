# 回归测试

在源码根目录用 JDK 17+ 执行 `.\mvnw.cmd clean verify`，Linux 或 macOS 使用 `sh ./mvnw clean verify`。常规构建仅运行单元测试。前端测试需要 Node.js 18+，执行 `node --test src/test/web/ledger.test.cjs`。

## MySQL 集成测试

只使用本机隔离的 MySQL 8 空库。两组测试各使用一个新库，测试类会检查 `127.0.0.1`、显式端口、以 `wuye_test_` 开头的库名以及空表条件。准备两个独立空库并授予测试账号迁移、读写权限。请在新终端设置 `DB_USERNAME`、`DB_PASSWORD` 和临时的 `APP_BOOTSTRAP_ADMIN_PASSWORD`，后者须为 15 至 128 位。请勿指向业务库。

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/wuye_test_demo?serverTimezone=Asia/Shanghai'
$env:APP_INITIALIZE_DEMO = 'true'
.\mvnw.cmd "-Dtest=BusinessServiceMySqlIT" test

$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/wuye_test_prod?serverTimezone=Asia/Shanghai'
$env:APP_INITIALIZE_DEMO = 'false'
.\mvnw.cmd "-Dtest=ProductionInitializationMySqlIT" test
```

- 演示库覆盖公司至项目逐级开户、跨组织限制、兼岗保护、管理岗位撤销、项目隔离、岗位权限、资料授权、会话失效、工单巡检、收费、宿舍、进销存、营收审批、付款限额、驳回重提和流程版本。
- 正式初始化库覆盖组织、项目、工资审批、凭证、流程版本与重启。没有提供有效管理员密码时，测试只检查拒绝初始化路径。
- 运行后由测试人员清理本次创建的临时库和环境变量。重复执行应重新创建空库。

## 界面复核

用本机演示配置启动。打开登录页并核对系统名称。管理员登录后检查运营看板，使用 Ctrl K 搜索收费台账，登记部分收款。查看待跟进工单并派单。新建小卖部库存后销售部分商品，在实时库存和销售汇总核对数量和金额。切换至手机宽度，验证侧栏折叠、收费记录、对话框和退出登录。
