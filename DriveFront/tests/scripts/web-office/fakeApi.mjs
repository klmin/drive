// web-office-ticket.test.mjs 전용 가짜 api — globalThis.webOfficeFake 로 오피스 연결 상태를 바꾸고 Post 호출을 모은다
export default {
    Get: async () => ({
        status: 200,
        data: {
            data: {
                officeConnectionType: globalThis.webOfficeFake.enabled ? 'onPremise' : 'none',
            },
        },
    }),
    Post: async (...args) => {
        globalThis.webOfficeFake.calls.push(args);
        return {
            code: 200,
            data: { url: 'https://office.test/cloud-office/api/open-document?ticket=issued' },
        };
    },
};
