type CloseFilledProps = {
    width?: number | string;
    height?: number | string;
    opacity?: number | string;
};

export function CloseFilled({ width = 12, height = 12, opacity = '.8' }: CloseFilledProps) {
    return (
        <svg
            width={width}
            height={height}
            viewBox="0 0 16 16"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
        >
            <path
                opacity={opacity}
                d="m7.667 8.536-3.382 3.382a.484.484 0 0 1-.348.141.472.472 0 0 1-.355-.141.479.479 0 0 1-.144-.352c0-.137.048-.254.144-.351l3.383-3.382-3.383-3.382a.484.484 0 0 1-.141-.348.472.472 0 0 1 .141-.355.479.479 0 0 1 .352-.144c.137 0 .254.048.351.144l3.382 3.383 3.382-3.383a.484.484 0 0 1 .348-.141.472.472 0 0 1 .355.141.479.479 0 0 1 .144.352.479.479 0 0 1-.144.351L8.369 7.833l3.383 3.382c.092.092.14.208.141.348a.472.472 0 0 1-.141.355.48.48 0 0 1-.352.145.479.479 0 0 1-.351-.145L7.667 8.536z"
                fill="currentColor" // 부모 속성 따라가도록 설정
            />
        </svg>
    );
}
