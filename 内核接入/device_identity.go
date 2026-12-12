package mobilev2

import (
	"crypto/ecdh"
	"encoding/base64"
	"errors"
)

// MigrateDeviceIdentity derives the existing account identifier before Android
// discards the legacy transport secret. Duola uses lease keys instead.
func MigrateDeviceIdentity(encoded string) (string, error) {
	private, err := base64.StdEncoding.DecodeString(encoded)
	if err != nil || len(private) != 32 || base64.StdEncoding.EncodeToString(private) != encoded {
		return "", errors.New("invalid previous device identity")
	}
	defer clear(private)
	key, err := ecdh.X25519().NewPrivateKey(private)
	if err != nil {
		return "", errors.New("invalid previous device identity")
	}
	return base64.StdEncoding.EncodeToString(key.PublicKey().Bytes()), nil
}
