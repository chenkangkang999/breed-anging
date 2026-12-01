export function getLocalGreeting(date) {
  const hour = date.getHours()
  if (hour < 5 || hour >= 18) return '晚上好'
  if (hour < 9) return '早上好'
  if (hour < 12) return '上午好'
  return '下午好'
}
