# 后端回归测试

常规测试在项目根目录执行 `.\mvnw.cmd verify`。构建目标为 Java 17。日常构建不连接 MySQL。

## MySQL 集成测试

两组集成测试共用数据库连接参数 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。每次运行使用单独的空库，数据库名称以 `wuye_test_` 开头，连接地址使用 `127.0.0.1` 并显式填写端口。例如 `jdbc:mysql://127.0.0.1:3306/wuye_test_01?serverTimezone=Asia/Shanghai`。测试账号需要该空库的建表、改表和数据读写权限。测试会拒绝包含已有表的数据库，执行完毕后由调用方清理临时库。

| 测试类 | 额外环境变量 | 检查范围 |
| --- | --- | --- |
| `BusinessServiceMySqlIT` | `APP_INITIALIZE_DEMO=true` | 全部台账读取、项目与岗位授权、审批驳回重提、流程版本、采购收货与付款、凭证、红黑榜、营收审批与月报 |
| `ProductionInitializationMySqlIT` | `APP_INITIALIZE_DEMO=false`，并设置至少 12 位的临时 `APP_BOOTSTRAP_ADMIN_PASSWORD` | 空库建公司、分公司、项目、人员和共管账户，工资审批及扣款、凭证、发布新流程版本、服务重启后核对旧审批 |

在 PowerShell 中为每组配置对应环境变量、选择新的空库后，分别执行以下命令。

```powershell
.\mvnw.cmd "-Dtest=BusinessServiceMySqlIT" test
.\mvnw.cmd "-Dtest=ProductionInitializationMySqlIT" test
```

未设置初始化密码或密码过短时，第二组只验证系统拒绝初始化并且未写入初始化完成标记。

## 已验证环境

Windows、JDK 25、MySQL 8.0.34、Maven Wrapper 3.9.9。常规测试、演示模式集成测试和正式初始化集成测试均通过。另用已有临时演示库验证了 Flyway 从 V5 到 V6 的升级，旧业务记录数量保持不变。

## 前端逻辑

在项目根目录使用 Node.js 18 或更高版本执行 `node --test src/test/web/ledger.test.cjs`。覆盖菜单、筛选、考勤去重、供应商项目范围、按类别归集已审批付款和手工评分表单。
