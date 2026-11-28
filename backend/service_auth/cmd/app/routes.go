package main

import (
	"net/http"

	"github.com/gorilla/mux"
	"github.com/prometheus/client_golang/prometheus/promhttp"

	"service_auth/internal/routing/auth"
	"service_auth/internal/routing/authdelete"
	"service_auth/internal/routing/refresh"
)

func (app *application) routes() *mux.Router {
	authHandler := auth.New(
		app.logger,
		app.timeProvider,
		app.authorizer,
	)
	authDeleteHandler := authdelete.New(
		app.logger,
		app.timeProvider,
		app.userResolver,
	)
	refreshHandler := refresh.New(
		app.logger,
		app.timeProvider,
		app.tokenRefresher,
	)

	r := mux.NewRouter()
	// is registered before /api/auth/social/{networkType} not to be shadowed by it
	r.Handle(
		"/api/auth/social/{networkType}/delete", // TODO: adds versioning
		http.HandlerFunc(authDeleteHandler.Delete),
	).Methods("POST", "OPTIONS")
	r.Handle(
		"/api/auth/social/{networkType}", // TODO: adds versioning
		app.sessionManager.LoadAndSave(http.HandlerFunc(authHandler.Auth)),
	).Methods("POST")
	r.Handle(
		"/api/auth/refresh",
		app.sessionManager.LoadAndSave(http.HandlerFunc(refreshHandler.Refresh)),
	).Methods("POST")

	r.Handle(
		"/metrics",
		promhttp.Handler(),
	).Methods("GET")

	return r
}
