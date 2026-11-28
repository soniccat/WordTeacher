package authdelete

import (
	"encoding/json"
	"errors"
	"models"
	"net/http"
	"service_auth/internal/service_models"
	"tools"
	"tools/logger"

	"github.com/google/uuid"
	"github.com/gorilla/mux"
)

type Handler struct {
	tools.BaseHandler
	userResolver userResolver
}

func New(
	logger *logger.Logger,
	timeProvider tools.TimeProvider,
	userResolver userResolver,
) *Handler {
	return &Handler{
		BaseHandler:  *tools.NewBaseHandler(logger, timeProvider),
		userResolver: userResolver,
	}
}

type Input struct {
	Token string `json:"token,omitempty"`
}

type Response struct {
	User ResponseUser `json:"user"`
}

type ResponseUser struct {
	Id          string `json:"id"`
	NetworkType string `json:"networkType"`
}

// Purpose:
//
//	Validate the input social network token and request the deletion of the account associated with it.
//	Is used by the web account deletion page (Google Play data deletion requirement).
//
// In:
//
//	Path: 	networkType
//	Header: deviceId, deviceType, appVersion
//	Body: 	Input
//
// Out:
//
//	Response
func (h *Handler) Delete(w http.ResponseWriter, r *http.Request) {
	// The deletion page can be hosted on an origin which differs from the api origin
	h.setCorsHeaders(w)
	if r.Method == http.MethodOptions { // answer the CORS preflight request
		w.WriteHeader(http.StatusOK)
		return
	}

	// Path params
	params := mux.Vars(r)
	networkType := params["networkType"]

	networkTypeInt, err := models.UserNetworkTypeFromString(networkType)
	if err != nil {
		h.SetError(w, err, http.StatusBadRequest)
		return
	}

	// Header params
	var deviceId = r.Header.Get(tools.HeaderDeviceId)
	if len(deviceId) == 0 {
		h.SetError(w, errors.New("deviceId is empty"), http.StatusBadRequest)
		return
	}

	var deviceType = r.Header.Get(tools.HeaderDeviceType)
	if len(deviceType) == 0 {
		h.SetError(w, errors.New("deviceType is empty"), http.StatusBadRequest)
		return
	}

	var appVersion = r.Header.Get(tools.HeaderAppVersion)
	if len(appVersion) == 0 {
		h.SetError(w, errors.New("appVersion is empty"), http.StatusBadRequest)
		return
	}

	// Body params
	var credentials Input
	err = json.NewDecoder(r.Body).Decode(&credentials)
	if err != nil {
		h.SetError(w, err, http.StatusBadRequest)
		return
	}

	ctx := logger.WrapContext(
		r.Context(),
		"logId", uuid.NewString(),
		"networkType", networkType,
		"deviceId", deviceId,
		"deviceType", deviceType,
		"appVersion", appVersion,
	)

	// Validate the social network token and resolve the user
	// Note: the user isn't created if it doesn't exist (unlike the auth handler)
	userWithNetwork, err := h.userResolver.ResolveUser(
		ctx,
		networkTypeInt,
		credentials.Token,
		deviceType,
	)
	if _, ok := err.(*service_models.ErrorInvalidToken); ok {
		h.SetError(w, err, http.StatusUnauthorized)
		return

	} else if err != nil {
		h.SetError(w, err, http.StatusInternalServerError)
		return
	}

	userId := ""
	if userWithNetwork.User != nil { // the user exists, has been created via the app
		userId = userWithNetwork.User.Id.Hex()
	}

	// TODO: delete the account with all the associated data
	// userWithNetwork.User - nil if the user doesn't exist, there is nothing to delete
	// userWithNetwork.Network.NetworkUserId - the id of the user in the social network

	h.Logger.Debug(ctx, "deleteHandler: user is "+userId+" network is "+networkType)

	response := Response{
		User: ResponseUser{
			Id:          userId,
			NetworkType: networkType,
		},
	}

	h.WriteResponse(w, response)
}

// Adds headers to allow browsers to send requests from any origin, because the deletion page
// can be hosted separately from the backend (for example on https://aglushkov.ru)
func (h *Handler) setCorsHeaders(w http.ResponseWriter) {
	w.Header().Set("Access-Control-Allow-Origin", "*")
	w.Header().Set("Access-Control-Allow-Methods", "POST, OPTIONS")
	w.Header().Set("Access-Control-Allow-Headers", "Content-Type, "+tools.HeaderDeviceId+", "+tools.HeaderDeviceType+", "+tools.HeaderAppVersion)
}
