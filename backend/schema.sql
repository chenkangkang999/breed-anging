-- Generated from Database.java metadata. Compatible table definitions for H2 MySQL mode and MySQL8.

CREATE TABLE IF NOT EXISTS ec_users (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(255),
  nickname VARCHAR(255),
  password_hash VARCHAR(255),
  role VARCHAR(255),
  sex VARCHAR(255),
  email VARCHAR(255),
  phone_number VARCHAR(255),
  status VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS ec_customers (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  customer_name VARCHAR(255),
  customer_sex VARCHAR(255),
  idcard VARCHAR(255),
  room_no VARCHAR(255),
  building_no VARCHAR(255),
  checkin_date VARCHAR(255),
  expiration_date VARCHAR(255),
  contact_tel VARCHAR(255),
  psychosomatic_state VARCHAR(255),
  attention VARCHAR(255),
  birthday VARCHAR(255),
  blood_type VARCHAR(255),
  filepath VARCHAR(255),
  status VARCHAR(255),
  customer_age BIGINT,
  bed_id BIGINT,
  user_id BIGINT,
  level_id BIGINT,
  height DECIMAL(12,2),
  weight DECIMAL(12,2)
);

CREATE TABLE IF NOT EXISTS ec_beds (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  room_no VARCHAR(255),
  bed_no VARCHAR(255),
  floor VARCHAR(255),
  status VARCHAR(255),
  remarks VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS ec_bed_history (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  start_date VARCHAR(255),
  end_date VARCHAR(255),
  bed_details VARCHAR(255),
  customer_id BIGINT,
  bed_id BIGINT,
  active BIGINT
);

CREATE TABLE IF NOT EXISTS ec_care_items (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  serial_number VARCHAR(255),
  nursing_name VARCHAR(255),
  message VARCHAR(255),
  status VARCHAR(255),
  execution_cycle VARCHAR(255),
  execution_times BIGINT,
  service_price DECIMAL(12,2)
);

CREATE TABLE IF NOT EXISTS ec_care_levels (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  level_name VARCHAR(255),
  level_status VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS ec_level_items (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  level_id BIGINT,
  item_id BIGINT
);

CREATE TABLE IF NOT EXISTS ec_services (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  buy_time VARCHAR(255),
  maturity_time VARCHAR(255),
  customer_id BIGINT,
  item_id BIGINT,
  level_id BIGINT,
  nurse_number BIGINT
);

CREATE TABLE IF NOT EXISTS ec_care_records (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  nursing_time VARCHAR(255),
  nursing_content VARCHAR(255),
  customer_id BIGINT,
  item_id BIGINT,
  nursing_count BIGINT,
  user_id BIGINT,
  service_id BIGINT
);

CREATE TABLE IF NOT EXISTS ec_outings (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  outgoing_reason VARCHAR(255),
  outgoing_time VARCHAR(255),
  expected_return_time VARCHAR(255),
  actual_return_time VARCHAR(255),
  escorted VARCHAR(255),
  relation VARCHAR(255),
  escorted_tel VARCHAR(255),
  audit_person VARCHAR(255),
  audit_time VARCHAR(255),
  remarks VARCHAR(255),
  customer_id BIGINT,
  audit_status BIGINT,
  created_by BIGINT
);

CREATE TABLE IF NOT EXISTS ec_checkouts (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  retreat_time VARCHAR(255),
  retreat_type VARCHAR(255),
  retreat_reason VARCHAR(255),
  audit_person VARCHAR(255),
  audit_time VARCHAR(255),
  remarks VARCHAR(255),
  customer_id BIGINT,
  audit_status BIGINT,
  created_by BIGINT
);

CREATE TABLE IF NOT EXISTS ec_foods (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  food_name VARCHAR(255),
  food_type VARCHAR(255),
  food_img VARCHAR(255),
  is_halal BIGINT,
  price DECIMAL(12,2)
);

CREATE TABLE IF NOT EXISTS ec_meals (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  week_day VARCHAR(255),
  taste VARCHAR(255),
  food_id BIGINT,
  meal_type BIGINT
);

CREATE TABLE IF NOT EXISTS ec_preferences (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  preferences VARCHAR(255),
  attention VARCHAR(255),
  remark VARCHAR(255),
  customer_id BIGINT
);

-- Additive bootstrap metadata. Database.initialize checks metadata before creating indexes.
CREATE TABLE IF NOT EXISTS ec_pay_orders (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no VARCHAR(255),
  subject VARCHAR(255),
  status VARCHAR(255),
  trade_no VARCHAR(255),
  created_at VARCHAR(255),
  paid_at VARCHAR(255),
  user_id BIGINT,
  amount DECIMAL(12,2)
);

CREATE TABLE IF NOT EXISTS ec_schema_migrations (
  version VARCHAR(64) PRIMARY KEY,
  description VARCHAR(255),
  status VARCHAR(32),
  details VARCHAR(2000),
  applied_at VARCHAR(64)
);
CREATE TABLE IF NOT EXISTS ec_integrity_locks (
  resource_name VARCHAR(64) PRIMARY KEY
);

-- Fresh-schema index definitions. Existing databases are migrated by Database.java,
-- which leaves legacy meal duplicates intact and records PENDING_REVIEW instead
-- of executing the meal unique-index DDL until an explicit cleanup is completed.
CREATE UNIQUE INDEX ec_pay_order_no_idx ON ec_pay_orders(order_no);
CREATE UNIQUE INDEX ec_username_idx ON ec_users(username);
CREATE UNIQUE INDEX ec_service_idx ON ec_services(customer_id,item_id);
CREATE UNIQUE INDEX ec_level_item_idx ON ec_level_items(level_id,item_id);
CREATE UNIQUE INDEX ec_preference_idx ON ec_preferences(customer_id);
CREATE UNIQUE INDEX ec_item_serial_idx ON ec_care_items(serial_number);
CREATE INDEX ec_customer_caregiver_idx ON ec_customers(user_id,status);
CREATE INDEX ec_history_bed_active_idx ON ec_bed_history(bed_id,active);
CREATE INDEX ec_history_customer_active_idx ON ec_bed_history(customer_id,active);
CREATE INDEX ec_care_customer_time_idx ON ec_care_records(customer_id,nursing_time);
CREATE INDEX ec_care_time_idx ON ec_care_records(nursing_time);
CREATE INDEX ec_outing_customer_audit_idx ON ec_outings(customer_id,audit_status);
CREATE INDEX ec_checkout_customer_audit_idx ON ec_checkouts(customer_id,audit_status);
CREATE UNIQUE INDEX ec_meal_slot_food_idx ON ec_meals(week_day,meal_type,food_id);

-- MutationAudit creates the same table on startup, including for existing databases.
CREATE TABLE IF NOT EXISTS ec_audit_events (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  occurred_at_utc VARCHAR(40) NOT NULL,
  actor_id BIGINT NOT NULL,
  actor_role VARCHAR(12) NOT NULL,
  action VARCHAR(24) NOT NULL,
  resource VARCHAR(36) NOT NULL
);

