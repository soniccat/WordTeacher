package authdelete

import (
	"bytes"
	"compress/gzip"
	"context"
	"encoding/json"
	"io"
	"models"
	"net/http"
	"net/http/httptest"
	"service_auth/internal/service_models"
	"strings"
	"testing"
	"time"
	"tools"
	"tools/logger"

	"github.com/gorilla/mux"
	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/suite"
)

type userResolverStub struct {
	resolvedUser *service_models.UserWithNetwork
	err          error
}

func (stub *userResolverStub) ResolveUser(
	ctx context.Context,
	networkType models.UserNetworkType,
	token string,
	deviceType string,
) (*service_models.UserWithNetwork, error) {
	return stub.resolvedUser, stub.err
}

type HandlerTestSuite struct {
	suite.Suite
	Handler *Handler
	Router  *mux.Router
}

func (suite *HandlerTestSuite) SetupTest() {
	logWriter := io.Discard
	suite.Handler = New(
		logger.New(logWriter, 100),
		&timeProviderStub{},
		&userResolverStub{},
	)

	suite.Router = mux.NewRouter()
	suite.Router.Handle(
		"/api/auth/social/{networkType}/delete",
		http.HandlerFunc(suite.Handler.Delete),
	).Methods("POST", "OPTIONS")
}

type timeProviderStub struct{}

func (stub *timeProviderStub) Now() time.Time {
	return time.Time{}
}

func (suite *HandlerTestSuite) sendRequest(method string, url string, headers map[string]string, body string) *httptest.ResponseRecorder {
	request := httptest.NewRequest(method, url, strings.NewReader(body))
	for name, value := range headers {
		request.Header.Set(name, value)
	}

	recorder := httptest.NewRecorder()
	suite.Router.ServeHTTP(recorder, request)
	return recorder
}

func (suite *HandlerTestSuite) TestOptionsHasCorsHeaders() {
	recorder := suite.sendRequest(http.MethodOptions, "/api/auth/social/google/delete", nil, "")

	assert.Equal(suite.T(), http.StatusOK, recorder.Code)
	assert.Equal(suite.T(), "*", recorder.Header().Get("Access-Control-Allow-Origin"))
	assert.Contains(suite.T(), recorder.Header().Get("Access-Control-Allow-Headers"), tools.HeaderDeviceType)
}

func (suite *HandlerTestSuite) TestInvalidNetworkType() {
	recorder := suite.sendRequest(http.MethodPost, "/api/auth/social/unknown/delete", nil, `{"token":"token"}`)

	assert.Equal(suite.T(), http.StatusBadRequest, recorder.Code)
	assert.Equal(suite.T(), "*", recorder.Header().Get("Access-Control-Allow-Origin"))
}

func (suite *HandlerTestSuite) TestMissingHeadersAndBody() {
	recorder := suite.sendRequest(http.MethodPost, "/api/auth/social/google/delete", nil, "")
	assert.Equal(suite.T(), http.StatusBadRequest, recorder.Code)

	headers := map[string]string{
		tools.HeaderDeviceId:   "deviceId",
		tools.HeaderDeviceType: "desktop",
		tools.HeaderAppVersion: "1.0",
	}
	recorder = suite.sendRequest(http.MethodPost, "/api/auth/social/google/delete", headers, "")
	assert.Equal(suite.T(), http.StatusBadRequest, recorder.Code)

	recorder = suite.sendRequest(http.MethodPost, "/api/auth/social/google/delete", headers, "not a json")
	assert.Equal(suite.T(), http.StatusBadRequest, recorder.Code)
}

func (suite *HandlerTestSuite) TestInvalidToken() {
	suite.Handler.userResolver = &userResolverStub{
		err: service_models.NewErrorInvalidToken(assert.AnError),
	}

	headers := map[string]string{
		tools.HeaderDeviceId:   "deviceId",
		tools.HeaderDeviceType: "desktop",
		tools.HeaderAppVersion: "1.0",
	}
	recorder := suite.sendRequest(http.MethodPost, "/api/auth/social/google/delete", headers, `{"token":"token"}`)

	assert.Equal(suite.T(), http.StatusUnauthorized, recorder.Code)
}

func (suite *HandlerTestSuite) TestUnknownError() {
	suite.Handler.userResolver = &userResolverStub{
		err: assert.AnError,
	}

	headers := map[string]string{
		tools.HeaderDeviceId:   "deviceId",
		tools.HeaderDeviceType: "desktop",
		tools.HeaderAppVersion: "1.0",
	}
	recorder := suite.sendRequest(http.MethodPost, "/api/auth/social/google/delete", headers, `{"token":"token"}`)

	assert.Equal(suite.T(), http.StatusInternalServerError, recorder.Code)
}

func (suite *HandlerTestSuite) TestSuccessResponse() {
	suite.Handler.userResolver = &userResolverStub{
		resolvedUser: &service_models.UserWithNetwork{
			User: &models.User{
				Id: [12]byte{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12},
			},
			Network: models.UserNetwork{
				NetworkType:   models.Google,
				NetworkUserId: "networkUserId",
			},
		},
	}

	headers := map[string]string{
		tools.HeaderDeviceId:   "deviceId",
		tools.HeaderDeviceType: "desktop",
		tools.HeaderAppVersion: "1.0",
	}
	recorder := suite.sendRequest(http.MethodPost, "/api/auth/social/google/delete", headers, `{"token":"token"}`)

	assert.Equal(suite.T(), http.StatusOK, recorder.Code)

	var response struct {
		Status string `json:"status"`
		Value  struct {
			User struct {
				Id          string `json:"id"`
				NetworkType string `json:"networkType"`
			} `json:"user"`
		} `json:"value"`
	}
	err := json.NewDecoder(gunzip(recorder)).Decode(&response)
	assert.NoError(suite.T(), err)

	assert.Equal(suite.T(), "ok", response.Status)
	assert.Equal(suite.T(), "0102030405060708090a0b0c", response.Value.User.Id)
	assert.Equal(suite.T(), "google", response.Value.User.NetworkType)
}

func gunzip(recorder *httptest.ResponseRecorder) io.Reader {
	gzipReader, err := gzip.NewReader(bytes.NewReader(recorder.Body.Bytes()))
	if err != nil {
		return strings.NewReader("")
	}
	return gzipReader
}

func TestHandlerTestSuite(t *testing.T) {
	suite.Run(t, new(HandlerTestSuite))
}
