-- life-timeline 首次部署：在 MySQL 5.7 上执行一次
-- 使用前把 CHANGE_ME_STRONG_PASSWORD 换成你的强密码，并与 .env 里的 MYSQL_PASSWORD 保持一致

CREATE DATABASE IF NOT EXISTS `life_timeline`
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

CREATE USER IF NOT EXISTS 'life_timeline'@'%'
  IDENTIFIED WITH mysql_native_password BY 'CHANGE_ME_STRONG_PASSWORD';

GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES
  ON `life_timeline`.* TO 'life_timeline'@'%';

FLUSH PRIVILEGES;
