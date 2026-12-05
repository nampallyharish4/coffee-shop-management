export const getHomePath = (user) => {
  if (!user) return '/login';
  const roles = Array.isArray(user.roles) ? user.roles : [];

  if (roles.some((role) => ['ROLE_ADMIN', 'ROLE_BARISTA'].includes(role))) {
    return '/dashboard';
  }
  if (roles.includes('ROLE_CASHIER')) return '/pos';
  return '/inventory';
};
