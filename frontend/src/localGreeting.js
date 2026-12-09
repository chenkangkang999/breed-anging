/**
 * 根据当前时间返回对应的时段问候语。
 * @param {Date} date 当前时间
 * @returns {string} 问候语（晚上好 / 早上好 / 上午好 / 下午好）
 */
export function getLocalGreeting(date) {
  const hour = date.getHours();
  if (hour < 5 || hour >= 18) return "晚上好";
  if (hour < 9) return "早上好";
  if (hour < 12) return "上午好";
  return "下午好";
}
