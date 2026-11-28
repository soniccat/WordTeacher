package authdelete

import (
	"context"
	"models"
	"service_auth/internal/service_models"
)

type userResolver interface {
	ResolveUser(
		ctx context.Context,
		networkType models.UserNetworkType,
		token string,
		deviceType string,
	) (*service_models.UserWithNetwork, error)
}
