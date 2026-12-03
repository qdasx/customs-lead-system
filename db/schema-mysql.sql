-- =====================================================================
-- 外贸客户开发系统 · MySQL 8.0 建表脚本（完整版）
-- 用法：
--   mysql -uroot -p -e "CREATE DATABASE customs DEFAULT CHARSET utf8mb4;"
--   mysql -uroot -p customs < db/schema-mysql.sql
-- 应用侧：--spring.profiles.active=mysql（配置 DB_URL / DB_USER / DB_PASSWORD）
-- 说明：
--   1. 开发环境默认 H2 文件库，由 JPA 自动建表；本脚本用于生产/联调 MySQL。
--   2. 结构与实体一一对应，包含安全、客户资源、邮件营销、审计、海关数据。
--   3. 字符集统一 utf8mb4，时间统一 datetime(6)。
-- =====================================================================

create table if not exists audit_log (created_at datetime(6), id bigint not null auto_increment, user_id bigint, result varchar(10), ip varchar(50), target_type varchar(50), username varchar(50), action varchar(100) not null, target_id varchar(100), error varchar(300), detail varchar(2000), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists auth_session (revoked bit not null, created_at datetime(6), expires_at datetime(6), user_id bigint not null, ip varchar(50), username varchar(50), token varchar(64) not null, user_agent varchar(300), primary key (token)) engine=InnoDB default charset=utf8mb4;
create table if not exists campaign (daily_limit integer, failed_count integer, rate_per_minute integer, sent_count integer, total_targets integer, created_at datetime(6), created_by bigint, finished_at datetime(6), id bigint not null auto_increment, started_at datetime(6), template_id bigint, status varchar(20), created_by_name varchar(50), name varchar(200) not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists campaign_target (campaign_id bigint not null, contact_id bigint, created_at datetime(6), customer_id bigint, id bigint not null auto_increment, contact_name varchar(100), company_name varchar(200), email varchar(200) not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists contact (deleted bit not null, is_primary bit, subscribed bit, created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, updated_at datetime(6), phone varchar(50), wechat varchar(50), name varchar(100), title varchar(100), email varchar(200), email_normalized varchar(200), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer (deleted bit not null, created_at datetime(6), created_by bigint, deleted_at datetime(6), id bigint not null auto_increment, owner_id bigint, updated_at datetime(6), version bigint not null, source varchar(20), status varchar(20), country varchar(50), industry varchar(50), owner_name varchar(50), name varchar(200) not null, normalized_name varchar(200), trade_company_key varchar(200), website varchar(200), remark varchar(1000), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer_domain (is_primary bit, verified bit not null, created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, domain varchar(200) not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer_merge_log (created_at datetime(6), id bigint not null auto_increment, source_id bigint not null, target_id bigint not null, operator varchar(50), source_name varchar(200), target_name varchar(200), detail varchar(1000), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer_phone (created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, label varchar(50), phone varchar(50), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer_share (created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, user_id bigint not null, permission varchar(10), granted_by varchar(50), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer_social (created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, platform varchar(30), account varchar(200), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists customer_tag (created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, tag varchar(50) not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists dedupe_review (similarity double not null, created_at datetime(6), customer_a bigint not null, customer_b bigint not null, handled_at datetime(6), id bigint not null auto_increment, status varchar(20), operator varchar(50), reason varchar(200), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists email_message (max_retry integer, retry_count integer, campaign_id bigint not null, contact_id bigint, created_at datetime(6), id bigint not null auto_increment, last_attempt_at datetime(6), sent_at datetime(6), updated_at datetime(6), status varchar(20), email varchar(200) not null, provider_message_id varchar(200), subject varchar(300), last_error varchar(500), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists email_template (deleted bit not null, created_at datetime(6), id bigint not null auto_increment, owner_id bigint, updated_at datetime(6), name varchar(100) not null, subject varchar(300) not null, text_body varchar(10000), html_body text, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists follow_up (contact_id bigint, created_at datetime(6), customer_id bigint not null, id bigint not null auto_increment, next_follow_at datetime(6), user_id bigint, type varchar(20), username varchar(50), content varchar(2000), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists leads (created_at datetime(6), id bigint not null auto_increment, updated_at datetime(6), country_code varchar(10), status varchar(20), owner varchar(50), company_key varchar(200), note varchar(500), company_name varchar(255), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists mail_attempt (attempt_no integer, created_at datetime(6), id bigint not null auto_increment, message_id bigint not null, result varchar(20), error_code varchar(50), detail varchar(500), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists outbox_event (attempts integer not null, created_at datetime(6), id bigint not null auto_increment, published_at datetime(6), status varchar(20), event_type varchar(50) not null, last_error varchar(300), payload varchar(2000), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists settings (config_value varchar(4000), config_key varchar(255) not null, primary key (config_key)) engine=InnoDB default charset=utf8mb4;
create table if not exists suppression (created_at datetime(6), id bigint not null auto_increment, reason varchar(20), domain varchar(200), email_normalized varchar(200) not null, source varchar(200), note varchar(300), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists sys_permission (sort integer, id bigint not null auto_increment, method varchar(10), type varchar(20) not null, name varchar(50), code varchar(100) not null, parent_code varchar(100), api_pattern varchar(200), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists sys_role (id bigint not null auto_increment, code varchar(50) not null, name varchar(50), description varchar(200), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists sys_role_permission (id bigint not null auto_increment, role_id bigint not null, permission_code varchar(100) not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists sys_user (must_change_password bit, created_at datetime(6), id bigint not null auto_increment, last_login_at datetime(6), phone varchar(20), status varchar(20), department varchar(50), display_name varchar(50), username varchar(50) not null, email varchar(100), password_hash varchar(200) not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists sys_user_role (id bigint not null auto_increment, role_id bigint not null, user_id bigint not null, primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists trade_bols (created_at datetime(6), id bigint not null auto_increment, company_country_code varchar(10), supplier_country_code varchar(10), arrival_date varchar(20), bol_type varchar(20), bol_number varchar(100), entry_port varchar(100), exit_port varchar(100), master_bol_number varchar(100), company_key varchar(200), supplier_key varchar(200), hs_codes varchar(2000), products varchar(4000), containers varchar(8000), company_name varchar(255), supplier_name varchar(255), teu varchar(255), weight varchar(255), primary key (id)) engine=InnoDB default charset=utf8mb4;
create table if not exists trade_companies (created_at datetime(6), id bigint not null auto_increment, total_shipments bigint, updated_at datetime(6), country_code varchar(10), primary_hs varchar(12), key_name varchar(200), companies varchar(2000), hs_codes varchar(2000), detail varchar(10000), address varchar(255), country varchar(255), email varchar(255), most_recent_shipment varchar(255), name varchar(255), phone varchar(255), type varchar(255), website varchar(255), primary key (id)) engine=InnoDB default charset=utf8mb4;

create index idx_audit_user on audit_log (user_id);
create index idx_audit_target on audit_log (target_type, target_id);
create index idx_audit_time on audit_log (created_at);
create index idx_session_user on auth_session (user_id);
create index idx_session_expire on auth_session (expires_at);
create index idx_campaign_status on campaign (status);
create index idx_campaign_created on campaign (created_at);
create index idx_target_campaign on campaign_target (campaign_id);
alter table campaign_target add constraint uk_campaign_contact unique (campaign_id, contact_id);
create index idx_contact_customer on contact (customer_id);
alter table contact add constraint uk_contact_email unique (email_normalized);
create index idx_customer_name on customer (name);
create index idx_customer_norm on customer (normalized_name);
create index idx_customer_owner on customer (owner_id);
create index idx_customer_country on customer (country);
create index idx_domain_customer on customer_domain (customer_id);
alter table customer_domain add constraint uk_domain unique (domain);
create index idx_merge_source on customer_merge_log (source_id);
create index idx_merge_target on customer_merge_log (target_id);
create index idx_phone_customer on customer_phone (customer_id);
create index idx_share_user on customer_share (user_id);
alter table customer_share add constraint uk_share unique (customer_id, user_id);
create index idx_social_customer on customer_social (customer_id);
create index idx_tag on customer_tag (tag);
alter table customer_tag add constraint uk_customer_tag unique (customer_id, tag);
create index idx_dedupe_status on dedupe_review (status);
create index idx_dedupe_pair on dedupe_review (customer_a, customer_b);
create index idx_message_status on email_message (status);
create index idx_message_email on email_message (email);
alter table email_message add constraint uk_message_campaign_contact unique (campaign_id, contact_id);
create index idx_template_name on email_template (name);
create index idx_followup_customer on follow_up (customer_id);
create index idx_followup_user on follow_up (user_id);
create index idx_followup_next on follow_up (next_follow_at);
create index idx_lead_status on leads (status);
create index idx_lead_updated on leads (updated_at);
alter table leads add constraint uk_lead_company unique (company_key);
create index idx_attempt_message on mail_attempt (message_id);
create index idx_outbox_status on outbox_event (status, id);
create index idx_suppression_domain on suppression (domain);
alter table suppression add constraint uk_suppression_email unique (email_normalized);
create index idx_perm_type on sys_permission (type);
alter table sys_permission add constraint uk_perm_code unique (code);
alter table sys_role add constraint uk_role_code unique (code);
alter table sys_role_permission add constraint uk_role_perm unique (role_id, permission_code);
alter table sys_user add constraint uk_user_username unique (username);
alter table sys_user_role add constraint uk_user_role unique (user_id, role_id);
create index idx_bol_company_name on trade_bols (company_name);
create index idx_bol_company_key on trade_bols (company_key);
create index idx_bol_supplier_name on trade_bols (supplier_name);
create index idx_bol_arrival on trade_bols (arrival_date);
alter table trade_bols add constraint uk_bol_number unique (bol_number);
create index idx_company_name on trade_companies (name);
create index idx_company_primary_hs on trade_companies (primary_hs);
create index idx_company_updated on trade_companies (updated_at);
alter table trade_companies add constraint uk_company_key unique (key_name);
