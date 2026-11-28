package service_models

import "tools"

type Configs struct {
	GoogleConfig   GoogleConfig
	VKIDConfig     VKIDConfig
	YandexIdConfig YandexIdConfig
	TelegramConfig TelegramConfig
}

type GoogleConfig struct {
	GoogleIdTokenAndroidAudience string `json:"googleIdTokenAndroidAudience"`
	GoogleIdTokenDesktopAudience string `json:"googleIdTokenDesktopAudience"`
}

type VKIDConfig struct {
	AndroidAccessToken string `json:"androidAccessToken"`
	DesktopAccessToken string `json:"desktopAccessToken"`
}

func (vk *VKIDConfig) AccessTokenByPlatform(platform string) *string {
	if platform == tools.DeviceTypeAndroid {
		return &vk.AndroidAccessToken
	}
	if platform == tools.DeviceTypeDesktop {
		return &vk.DesktopAccessToken
	}
	return nil
}

type YandexIdConfig struct {
	ClientId string `json:"clientId"`
}

type TelegramConfig struct {
	ClientId string `json:"clientId"`
}
