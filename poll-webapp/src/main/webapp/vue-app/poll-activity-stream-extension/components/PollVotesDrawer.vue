<!--
  This file is part of the Meeds project (https://meeds.io/).

  Copyright (C) 2026 Meeds Association contact@meeds.io

  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU Lesser General Public
  License as published by the Free Software Foundation; either
  version 3 of the License, or (at your option) any later version.
  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
  Lesser General Public License for more details.

  You should have received a copy of the GNU Lesser General Public License
  along with this program; if not, write to the Free Software Foundation,
  Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
-->
<template>
  <!-- One drawer for the whole page, mounted by main.js: it opens on the event of the voters of a card -->
  <exo-drawer
    ref="pollVotesDrawer"
    id="pollVotesDrawer"
    :right="!$vuetify.rtl"
    allow-expand
    disable-pull-to-refresh>
    <template slot="title">
      <span class="pollVotesDrawerTitle" v-text="$t('activity.poll.votesDrawer.title')"></span>
    </template>
    <template slot="titleIcons">
      <!-- A link: the browser saves the file, the voters never go through the page -->
      <v-btn
        v-if="canExport"
        id="pollVotesDrawerExportButton"
        :href="exportUrl"
        :aria-label="$t('activity.poll.votesDrawer.export')"
        :title="$t('activity.poll.votesDrawer.export')"
        icon>
        <v-icon
          aria-hidden="true"
          class="icon-default-color"
          size="20">
          fa-download
        </v-icon>
      </v-btn>
    </template>
    <template slot="content">
      <div class="pollVotesDrawerContent pa-5">
        <div
          v-if="error"
          class="pollVotesDrawerError text-subtitle mb-4"
          role="alert"
          v-text="$t('activity.poll.votesDrawer.error')"></div>
        <template v-if="poll">
          <div
            class="pollVotesDrawerQuestion text-body font-weight-bold"
            v-sanitized-html="poll.question"></div>
          <div class="pollVotesDrawerTotal text-subtitle mt-1" v-text="votersLabel(poll.totalVoters)"></div>
          <section
            v-for="option in options"
            :key="option.id"
            :aria-labelledby="`pollVotesDrawerOption-${option.id}`"
            class="pollVotesDrawerOption mt-6">
            <div class="d-flex align-center">
              <span
                :id="`pollVotesDrawerOption-${option.id}`"
                class="pollVotesDrawerOptionName text-body font-weight-bold text-start flex-grow-1 text-break"
                v-sanitized-html="option.description"></span>
              <span class="pollVotesDrawerOptionCount text-subtitle ps-3" v-text="votersLabel(option.votersCount)"></span>
            </div>
            <ul class="pollVotesDrawerVoters pa-0 ma-0">
              <li
                v-for="voter in votersOf(option)"
                :key="voter.id"
                class="pollVotesDrawerVoter">
                <exo-user-avatar
                  :identity="$pollUtils.voterIdentity(voter)"
                  :popover="false"
                  :size="28"
                  extra-class="my-2"
                  text-style />
              </li>
            </ul>
            <v-btn
              v-if="hasMore(option)"
              :aria-label="$t('activity.poll.votesDrawer.seeMore.ariaLabel', {0: optionName(option)})"
              :loading="isLoading(option)"
              class="pollVotesDrawerSeeMore px-0"
              color="primary"
              text
              @click="seeMore(option)">
              {{ $t('activity.poll.votesDrawer.seeMore') }}
            </v-btn>
          </section>
        </template>
      </div>
    </template>
  </exo-drawer>
</template>
<script>
// The Votes drawer gives the voters of an option ten at a time (R-P3)
const PAGE_SIZE = 10;

export default {
  data: () => ({
    poll: null,
    // By option id: the voters read so far, the number of votes already asked for, and whether a page is on its way
    pages: {},
    error: false,
    loadId: 0,
  }),
  computed: {
    options() {
      return this.poll?.options || [];
    },
    // The server decides who may export; an anonymous poll is never exported, so the icon is not shown for it either
    canExport() {
      return !!(this.poll?.canExport && this.poll?.votesVisible);
    },
    // The browser tells its time zone, which gives the day in the name of the file
    exportUrl() {
      const timeZone = new Intl.DateTimeFormat().resolvedOptions().timeZone;
      return `/poll/rest/polls/${this.poll?.id}/voters/export${timeZone ? `?timeZone=${encodeURIComponent(timeZone)}` : ''}`;
    },
  },
  created() {
    document.addEventListener('poll-votes-drawer-open', this.open);
  },
  beforeDestroy() {
    document.removeEventListener('poll-votes-drawer-open', this.open);
  },
  methods: {
    async open(event) {
      // A drawer opened again while the previous reading is not over: only the last one shows
      const loadId = ++this.loadId;
      this.poll = null;
      this.pages = {};
      this.error = false;
      const drawer = this.$refs.pollVotesDrawer;
      drawer.open();
      drawer.startLoading();
      try {
        const poll = await this.$pollService.getPollById(event?.detail?.pollId);
        if (loadId !== this.loadId) {
          return;
        }
        poll.options.forEach(option => this.$set(this.pages, option.id, {voters: [], asked: 0, loading: false}));
        this.poll = poll;
        await Promise.all(poll.options.filter(option => option.votersCount > 0).map(option => this.readPage(option)));
      } catch (e) {
        if (loadId === this.loadId) {
          this.error = true;
        }
      } finally {
        if (loadId === this.loadId) {
          drawer.endLoading();
        }
      }
    },
    async readPage(option) {
      const page = this.pages[option.id];
      // A second request while a page is on its way would read the same offset and skip the next ten voters
      if (page.loading) {
        return;
      }
      const loadId = this.loadId;
      page.loading = true;
      try {
        const voters = await this.$pollService.getOptionVoters(this.poll.id, option.id, page.asked, PAGE_SIZE);
        if (loadId === this.loadId) {
          // A vote cast since the last page moves the list by one: a voter already shown is not listed twice
          const known = new Set(page.voters.map(voter => voter.id));
          page.voters.push(...voters.filter(voter => !known.has(voter.id)));
          // The votes asked for, not the voters received: a voter whose account is gone is not in the page
          page.asked += PAGE_SIZE;
        }
      } catch (e) {
        if (loadId === this.loadId) {
          this.error = true;
        }
      } finally {
        page.loading = false;
      }
    },
    votersLabel(count) {
      return this.$t(count === 1 ? 'activity.poll.single.voter.label' : 'activity.poll.many.voters.label', {0: count});
    },
    seeMore(option) {
      this.error = false;
      return this.readPage(option);
    },
    votersOf(option) {
      return this.pages[option.id]?.voters || [];
    },
    hasMore(option) {
      return (this.pages[option.id]?.asked || 0) < option.votersCount;
    },
    isLoading(option) {
      return !!this.pages[option.id]?.loading;
    },
    // The name of the option as text, for the label of "See more"
    optionName(option) {
      return new DOMParser().parseFromString(option.description || '', 'text/html').body.textContent;
    },
  },
};
</script>
