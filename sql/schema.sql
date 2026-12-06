-- ============================================================
-- 仿 bilibili 数据库建库建表脚本（MySQL 8 / utf8mb4）
--
-- 用法：
--   mysql -u root -p < backend/sql/schema.sql              -- 建库 + 建表
--   mysql -u root -p bilibili < backend/sql/data.sql        -- 可选：导入演示数据
--
-- 说明：
--   1. 全部使用 CREATE TABLE IF NOT EXISTS，重复执行不会报错、不会清空已有数据；
--   2. 需要“清空重建”时，取消下面第 2 节的注释后再执行；
--   3. 表结构与实体类（com.bilibili.backend.entity）一一对应，
--      改实体字段时必须同步本文件与 src/main/resources/schema.sql（H2 版本）。
-- ============================================================

-- 1. 建库
CREATE DATABASE IF NOT EXISTS bilibili
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE bilibili;

-- 2. 可选：清空重建（会删除全部数据，默认注释掉）
-- SET FOREIGN_KEY_CHECKS = 0;
-- DROP TABLE IF EXISTS hot_word;
-- DROP TABLE IF EXISTS user_video_history;
-- DROP TABLE IF EXISTS user_follow;
-- DROP TABLE IF EXISTS video_interaction;
-- DROP TABLE IF EXISTS comments;
-- DROP TABLE IF EXISTS banners;
-- DROP TABLE IF EXISTS video_tag;
-- DROP TABLE IF EXISTS upload_sessions;
-- DROP TABLE IF EXISTS videos;
-- DROP TABLE IF EXISTS users;
-- SET FOREIGN_KEY_CHECKS = 1;

-- 3. 用户表
CREATE TABLE IF NOT EXISTS users (
  user_id       BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '用户ID',
  username      VARCHAR(32)  NOT NULL UNIQUE COMMENT '登录名',
  phone         VARCHAR(20)  DEFAULT NULL UNIQUE COMMENT '手机号（可空）',
  password_hash VARCHAR(64)  NOT NULL COMMENT '密码 SHA-256 摘要',
  nickname      VARCHAR(32)  NOT NULL COMMENT '展示昵称',
  avatar        VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '头像 URL（空则前端显示占位图）',
  level         INT          NOT NULL DEFAULT 1 COMMENT '等级',
  signature     VARCHAR(255) NOT NULL DEFAULT '' COMMENT '个性签名',
  intro         VARCHAR(2000) NOT NULL DEFAULT '' COMMENT '个人简介',
  banner_start  VARCHAR(32)  NOT NULL DEFAULT '#7f7fd5' COMMENT '空间横幅起始色',
  banner_end    VARCHAR(32)  NOT NULL DEFAULT '#91eae4' COMMENT '空间横幅结束色',
  follows_count INT          NOT NULL DEFAULT 0 COMMENT '关注数（冗余统计）',
  fans_count    INT          NOT NULL DEFAULT 0 COMMENT '粉丝数（冗余统计）',
  likes_count   BIGINT       NOT NULL DEFAULT 0 COMMENT '获赞数（冗余统计）',
  register_time DATETIME     NOT NULL COMMENT '注册时间',
  city          VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '所在城市',
  KEY idx_users_register (register_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- 4. 视频表
CREATE TABLE IF NOT EXISTS videos (
  video_id        BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '视频ID',
  user_id         BIGINT       NOT NULL COMMENT 'UP 主 users.user_id',
  title           VARCHAR(255) NOT NULL COMMENT '标题',
  cover           VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '封面 URL',
  video_url       VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '视频流地址',
  duration        INT          NOT NULL DEFAULT 0 COMMENT '时长（秒）',
  plays           BIGINT       NOT NULL DEFAULT 0 COMMENT '播放量',
  likes_count     BIGINT       NOT NULL DEFAULT 0 COMMENT '点赞数',
  coins_count     BIGINT       NOT NULL DEFAULT 0 COMMENT '投币数',
  favorites_count BIGINT       NOT NULL DEFAULT 0 COMMENT '收藏数',
  shares_count    BIGINT       NOT NULL DEFAULT 0 COMMENT '分享数',
  danmaku_count   BIGINT       NOT NULL DEFAULT 0 COMMENT '弹幕数（历史字段，保留兼容）',
  description     TEXT COMMENT '简介',
  publish_time    DATETIME     NOT NULL COMMENT '发布时间',
  status          INT          NOT NULL DEFAULT 1 COMMENT '1 上架 / 0 下架',
  KEY idx_videos_user (user_id),
  KEY idx_videos_publish (publish_time),
  KEY idx_videos_plays (plays),
  CONSTRAINT fk_videos_user FOREIGN KEY (user_id) REFERENCES users(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频';

-- 5. 分片上传会话表
--    注意：cover_url / title / description 必须存在，
--    UploadSessionEntity 会查询这三列，缺少时上传相关接口全部报 500。
CREATE TABLE IF NOT EXISTS upload_sessions (
  upload_id        VARCHAR(64) PRIMARY KEY COMMENT '上传任务ID（UUID）',
  user_id          BIGINT       NOT NULL COMMENT '上传用户',
  file_name        VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_size        BIGINT       NOT NULL COMMENT '文件总大小（字节）',
  total_chunks     INT          NOT NULL COMMENT '总分片数',
  uploaded_chunks  TEXT COMMENT '已上传分片索引（JSON 数组，完成后写入）',
  status           VARCHAR(20)  NOT NULL DEFAULT 'uploading'
                   COMMENT '状态：uploading/processing/merging/completed/failed',
  created_at       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  cover_url        VARCHAR(500) COMMENT '封面图片 URL（合并前可通过 uploadId 上传）',
  title            VARCHAR(255) COMMENT '投稿标题',
  description      TEXT COMMENT '投稿简介',
  file_id          VARCHAR(80)  COMMENT '合并后的文件ID',
  file_path        VARCHAR(500) COMMENT '合并后的文件路径',
  actual_file_size BIGINT       COMMENT '实际文件大小（字节）',
  completed_at     DATETIME     COMMENT '完成时间',
  updated_at       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
  KEY idx_upload_user (user_id),
  KEY idx_upload_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分片上传会话';

-- 6. 视频标签
CREATE TABLE IF NOT EXISTS video_tag (
  tag_id   BIGINT AUTO_INCREMENT PRIMARY KEY,
  video_id BIGINT      NOT NULL COMMENT 'videos.video_id',
  tag_name VARCHAR(32) NOT NULL COMMENT '标签名',
  CONSTRAINT uk_video_tag UNIQUE (video_id, tag_name),
  KEY idx_tag_name (tag_name),
  CONSTRAINT fk_tag_video FOREIGN KEY (video_id) REFERENCES videos(video_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频标签';

-- 7. 首页轮播
CREATE TABLE IF NOT EXISTS banners (
  banner_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
  title          VARCHAR(100) NOT NULL COMMENT '主标题',
  subtitle       VARCHAR(200) NOT NULL DEFAULT '' COMMENT '副标题',
  tag            VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '角标文案',
  gradient_start VARCHAR(32)  NOT NULL DEFAULT '#fb7299' COMMENT '渐变色起点',
  gradient_end   VARCHAR(32)  NOT NULL DEFAULT '#ff9a76' COMMENT '渐变色终点',
  url            VARCHAR(500) NOT NULL DEFAULT '' COMMENT '落地页',
  sort_order     INT          NOT NULL DEFAULT 0 COMMENT '排序',
  enabled        INT          NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='首页轮播';

-- 8. 评论（parent_id = 0 为一级评论，其余指向一级评论实现楼中楼）
CREATE TABLE IF NOT EXISTS comments (
  comment_id  BIGINT AUTO_INCREMENT PRIMARY KEY,
  video_id    BIGINT        NOT NULL,
  user_id     BIGINT        NOT NULL,
  parent_id   BIGINT        NOT NULL DEFAULT 0 COMMENT '0 为一级评论',
  content     VARCHAR(1000) NOT NULL,
  likes       INT           NOT NULL DEFAULT 0,
  status      INT           NOT NULL DEFAULT 1 COMMENT '1 正常 / 0 隐藏',
  create_time DATETIME      NOT NULL,
  KEY idx_comments_video (video_id, parent_id, create_time),
  KEY idx_comments_user (user_id),
  CONSTRAINT fk_comment_video FOREIGN KEY (video_id) REFERENCES videos(video_id) ON DELETE CASCADE,
  CONSTRAINT fk_comment_user FOREIGN KEY (user_id) REFERENCES users(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评论';

-- 9. 视频交互（点赞/投币/收藏共用，靠 interaction_type 区分）
CREATE TABLE IF NOT EXISTS video_interaction (
  interaction_id   BIGINT AUTO_INCREMENT PRIMARY KEY,
  video_id         BIGINT      NOT NULL,
  user_id          BIGINT      NOT NULL,
  interaction_type VARCHAR(16) NOT NULL COMMENT 'like/coin/favorite',
  create_time      DATETIME    NOT NULL,
  CONSTRAINT uk_video_user_type UNIQUE (video_id, user_id, interaction_type),
  KEY idx_interaction_user (user_id, interaction_type),
  CONSTRAINT fk_interaction_video FOREIGN KEY (video_id) REFERENCES videos(video_id) ON DELETE CASCADE,
  CONSTRAINT fk_interaction_user FOREIGN KEY (user_id) REFERENCES users(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='点赞/投币/收藏';

-- 10. 用户关注
CREATE TABLE IF NOT EXISTS user_follow (
  follow_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
  follower_id  BIGINT   NOT NULL COMMENT '关注者 users.user_id',
  following_id BIGINT   NOT NULL COMMENT '被关注者 users.user_id',
  create_time  DATETIME NOT NULL,
  CONSTRAINT uk_follow UNIQUE (follower_id, following_id),
  KEY idx_follow_following (following_id),
  CONSTRAINT fk_follow_from FOREIGN KEY (follower_id) REFERENCES users(user_id),
  CONSTRAINT fk_follow_to FOREIGN KEY (following_id) REFERENCES users(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户关注';

-- 11. 观看历史（每人每视频一条，重复观看刷新 watch_time）
CREATE TABLE IF NOT EXISTS user_video_history (
  history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT   NOT NULL,
  video_id   BIGINT   NOT NULL,
  watch_time DATETIME NOT NULL COMMENT '最近观看时间',
  CONSTRAINT uk_history UNIQUE (user_id, video_id),
  KEY idx_history_user_time (user_id, watch_time),
  CONSTRAINT fk_history_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
  CONSTRAINT fk_history_video FOREIGN KEY (video_id) REFERENCES videos(video_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='观看历史';

-- 12. 热搜词
CREATE TABLE IF NOT EXISTS hot_word (
  word_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
  word         VARCHAR(64) NOT NULL UNIQUE COMMENT '热搜词',
  search_count BIGINT      NOT NULL DEFAULT 0 COMMENT '搜索次数',
  KEY idx_hot_word_count (search_count)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='热搜词';

-- 完成。演示数据（可选）：
--   mysql -u root -p bilibili < backend/sql/data.sql
