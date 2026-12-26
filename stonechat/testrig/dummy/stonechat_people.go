// Copyright (c) 2026 gureet
//
// SPDX-License-Identifier: AGPL-3.0-only
// Please see LICENSE files in the repository root for full details.

// M17: added by rig.sh to the rig's copy of dummybridge, so that the app's New chat screen has a bridge with a contact
// list and a search to run against. It is not built from this repository on its own.

package connector

import (
	"context"
	"strings"

	"maunium.net/go/mautrix/bridgev2"
	"maunium.net/go/mautrix/bridgev2/networkid"
)

var (
	_ bridgev2.ContactListingNetworkAPI = (*DummyClient)(nil)
	_ bridgev2.UserSearchingNetworkAPI  = (*DummyClient)(nil)
)

func stonechatCapabilities() *bridgev2.NetworkGeneralCapabilities {
	return &bridgev2.NetworkGeneralCapabilities{
		Provisioning: bridgev2.ProvisioningCapabilities{
			ResolveIdentifier: bridgev2.ResolveIdentifierCapabilities{
				CreateDM:       true,
				LookupUsername: true,
				ContactList:    true,
				Search:         true,
			},
		},
	}
}

// The made-up address book of every login.
var stonechatContacts = []struct{ id, name string }{
	{"rig-alice", "Rig Alice"},
	{"rig-bruno", "Rig Bruno"},
}

func (dc *DummyClient) GetContactList(ctx context.Context) ([]*bridgev2.ResolveIdentifierResponse, error) {
	return dc.stonechatPeople(ctx, "")
}

func (dc *DummyClient) SearchUsers(ctx context.Context, query string) ([]*bridgev2.ResolveIdentifierResponse, error) {
	return dc.stonechatPeople(ctx, query)
}

func (dc *DummyClient) stonechatPeople(ctx context.Context, query string) ([]*bridgev2.ResolveIdentifierResponse, error) {
	var people []*bridgev2.ResolveIdentifierResponse
	for _, contact := range stonechatContacts {
		if !strings.Contains(strings.ToLower(contact.name), strings.ToLower(query)) {
			continue
		}
		userID := networkid.UserID(contact.id)
		ghost, err := dc.UserLogin.Bridge.GetGhostByID(ctx, userID)
		if err != nil {
			return nil, err
		}
		name := contact.name
		info := &bridgev2.UserInfo{Name: &name, Identifiers: []string{"dummy:" + contact.id}}
		// Name the ghost now: the bridge does not do it for a contact list, and dummybridge would otherwise name it
		// after its ID when a chat is made.
		if ghost.Name == "" {
			ghost.UpdateInfo(ctx, info)
		}
		people = append(people, &bridgev2.ResolveIdentifierResponse{Ghost: ghost, UserID: userID, UserInfo: info})
	}
	return people, nil
}
