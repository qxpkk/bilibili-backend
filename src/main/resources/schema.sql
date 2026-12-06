-- ============================================================
-- H2（MySQL 兼容模式）建表脚本 —— dev profile 启动时自动执行
--
-- 与 MySQL 版 backend/sql/schema.sql 一一对应，只是去掉了
-- MySQL 专有语法（ENGINE / COMMENT / 外键与索引声明）。
-- 改表结构时两个文件必须同步修改，否则 H2 与 MySQL 行为会不一致。
--
-- upload_sessions 状态流转：
--   uploading -> processing -> merging -> completed / failed
-- ============================================================

CREATE TABLE IF NOT EXISTS users (
  user_id       BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(32)  NOT NULL UNIQUE,
  phone         VARCHAR(20)  DEFAULT NULL UNIQUE,
  password_hash VARCHAR(64)  NOT NULL,
  nickname      VARCHAR(32)  NOT NULL,
  avatar        VARCHAR(1024) NOT NULL DEFAULT '',
  level         INT          NOT NULL DEFAULT 1,
  signature     VARCHAR(255) NOT NULL DEFAULT '',
  intro         VARCHAR(2000) NOT NULL DEFAULT '',
  banner_start  VARCHAR(32)  NOT NULL DEFAULT '#7f7fd5',
  banner_end    VARCHAR(32)  NOT NULL DEFAULT '#91eae4',
  follows_count INT          NOT NULL DEFAULT 0,
  fans_count    INT          NOT NULL DEFAULT 0,
  likes_count   BIGINT       NOT NULL DEFAULT 0,
  register_time DATETIME     NOT NULL,
  city          VARCHAR(32)  NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS videos (
  video_id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id          BIGINT       NOT NULL,
  title            VARCHAR(255) NOT NULL,
  cover            VARCHAR(1024) NOT NULL DEFAULT '',
  video_url        VARCHAR(1024) NOT NULL DEFAULT '',
  duration         INT          NOT NULL DEFAULT 0,
  plays            BIGINT       NOT NULL DEFAULT 0,
  likes_count      BIGINT       NOT NULL DEFAULT 0,
  coins_count      BIGINT       NOT NULL DEFAULT 0,
  favorites_count  BIGINT       NOT NULL DEFAULT 0,
  shares_count     BIGINT       NOT NULL DEFAULT 0,
  danmaku_count    BIGINT       NOT NULL DEFAULT 0,
  description      TEXT,
  publish_time     DATETIME     NOT NULL,
  status           INT          NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS upload_sessions (
  upload_id        VARCHAR(64) PRIMARY KEY,
  user_id          BIGINT NOT NULL,
  file_name        VARCHAR(255) NOT NULL,
  file_size        BIGINT NOT NULL,
  total_chunks     INT NOT NULL,
  uploaded_chunks  TEXT,
  status           VARCHAR(20) NOT NULL DEFAULT 'uploading',
  created_at       DATETIME DEFAULT CURRENT_TIMESTAMP,
  cover_url        VARCHAR(500),
  title            VARCHAR(255),
  description      TEXT,
  file_id          VARCHAR(80),
  file_path        VARCHAR(500),
  actual_file_size BIGINT,
  completed_at     DATETIME,
  updated_at       DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS video_tag (
  tag_id   BIGINT AUTO_INCREMENT PRIMARY KEY,
  video_id BIGINT NOT NULL,
  tag_name VARCHAR(32) NOT NULL,
  CONSTRAINT uk_video_tag UNIQUE (video_id, tag_name)
);

CREATE TABLE IF NOT EXISTS banners (
  banner_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
  title          VARCHAR(100) NOT NULL,
  subtitle       VARCHAR(200) NOT NULL DEFAULT '',
  tag            VARCHAR(32)  NOT NULL DEFAULT '',
  gradient_start VARCHAR(32)  NOT NULL DEFAULT '#fb7299',
  gradient_end   VARCHAR(32)  NOT NULL DEFAULT '#ff9a76',
  url            VARCHAR(500) NOT NULL DEFAULT '',
  sort_order     INT NOT NULL DEFAULT 0,
  enabled        INT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS comments (
  comment_id  BIGINT AUTO_INCREMENT PRIMARY KEY,
  video_id    BIGINT NOT NULL,
  user_id     BIGINT NOT NULL,
  parent_id   BIGINT NOT NULL DEFAULT 0,
  content     VARCHAR(1000) NOT NULL,
  likes       INT NOT NULL DEFAULT 0,
  status      INT NOT NULL DEFAULT 1,
  create_time DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS video_interaction (
  interaction_id   BIGINT AUTO_INCREMENT PRIMARY KEY,
  video_id         BIGINT NOT NULL,
  user_id          BIGINT NOT NULL,
  interaction_type VARCHAR(16) NOT NULL,
  create_time      DATETIME NOT NULL,
  CONSTRAINT uk_video_user_type UNIQUE (video_id, user_id, interaction_type)
);

CREATE TABLE IF NOT EXISTS user_follow (
  follow_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
  follower_id  BIGINT NOT NULL,
  following_id BIGINT NOT NULL,
  create_time  DATETIME NOT NULL,
  CONSTRAINT uk_follow UNIQUE (follower_id, following_id)
);

CREATE TABLE IF NOT EXISTS user_video_history (
  history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT NOT NULL,
  video_id   BIGINT NOT NULL,
  watch_time DATETIME NOT NULL,
  CONSTRAINT uk_history UNIQUE (user_id, video_id)
);

CREATE TABLE IF NOT EXISTS hot_word (
  word_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
  word         VARCHAR(64) NOT NULL UNIQUE,
  search_count BIGINT NOT NULL DEFAULT 0
);
