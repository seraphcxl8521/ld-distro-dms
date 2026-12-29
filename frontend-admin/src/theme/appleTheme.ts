// Apple HIG 浅色主题 Token：统一 PC 管理端视觉基线
import type { ThemeConfig } from 'ant-design-vue/es/config-provider/context'

const appleTheme: ThemeConfig = {
  token: {
    colorPrimary: '#0071E3',
    colorSuccess: '#34C759',
    colorWarning: '#FF9500',
    colorError: '#FF3B30',
    colorBgLayout: '#F5F5F7',
    colorBgContainer: '#FFFFFF',
    colorBorderSecondary: '#E5E5EA',
    colorText: '#1D1D1F',
    colorTextSecondary: '#6E6E73',
    colorTextTertiary: '#86868B',
    borderRadius: 8,
    borderRadiusLG: 12,
    fontFamily:
      '-apple-system, BlinkMacSystemFont, "SF Pro Text", "SF Pro Display", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif',
  },
}

export default appleTheme
