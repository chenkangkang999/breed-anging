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

