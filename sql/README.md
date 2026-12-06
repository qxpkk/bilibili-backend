# 数据库脚本

| 文件 | 用途 |
| --- | --- |
| `schema.sql` | MySQL 8 建库建表（唯一权威表结构，含索引、外键、字段注释） |
| `data.sql` | 演示数据，可选导入（账号 `qxp` / `123456`） |

## 初始化

```bash
mysql -u root -p < backend/sql/schema.sql
mysql -u root -p bilibili < backend/sql/data.sql   # 可选
```

`schema.sql` 的建表语句均为 `CREATE TABLE IF NOT EXISTS`，重复执行不会报错，也不会清空已有数据；
需要重建时先手动 `DROP DATABASE bilibili;` 再执行。

## 与 H2 演示库保持同步

dev profile 使用 `src/main/resources/schema.sql` 与 `src/main/resources/data.sql`（H2 语法），
两套脚本内容一一对应。修改表结构时请同时修改，避免 H2 与 MySQL 行为不一致。
